package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.net.PressActionPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * [wpd] The press's desk (right-click a printing press): four tabs. <b>Today</b>: the issue's headline and standfirst, to
 * read in full (the newspaper's own screen) or a copy to buy. <b>Letters</b>: a letter to the editor, a topic and a
 * stance picked and its words typed; the editor decides. <b>Notices</b>: a classified (a house, a job, goods, a
 * partner) and adverts for the player's own shops and firms. <b>The paper</b>: who edits it and reports, its line, its
 * readers and its takings; its owner sets its line and its price. The server answers each button with the page again.
 */
public class PressDeskScreen extends Screen {

    private static final String[] TABS = { "Today", "Letters", "Notices", "The paper" };
    private static final String[][] TOPICS = { { "taxes", "the taxes" }, { "budget", "the budget" }, { "watch", "the watch" }, { "schooling", "schooling" },
        { "homes", "homes and rents" }, { "rest", "rest days" }, { "customs", "the old customs" } };
    private static final String[][] KINDS = { { "goods", "Goods for sale" }, { "house", "A house to let" }, { "job", "A job going" }, { "partner", "A partner sought" } };
    private static final String[] PARTIES = { "HEARTH", "LEDGER", "LANTERN", "WATCH", "OLD_ROAD", "GREENWOOD" };

    private CompoundTag page;
    private int tab, topic, kind;
    private boolean inFavour = true;
    private int left, top, w, h;
    private EditBox words;
    private String typed = "";

    public PressDeskScreen(CompoundTag page) {
        super(Component.literal("The press"));
        this.page = page;
    }

    public void update(CompoundTag page) {
        this.page = page;
        if (page.contains("said") && !page.getString("said").startsWith("!")) typed = "";
        rebuildWidgets();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void send(CompoundTag a) {
        PacketDistributor.sendToServer(new PressActionPayload(a));
    }

    private static CompoundTag act(String what) {
        CompoundTag a = new CompoundTag();
        a.putString("act", what);
        return a;
    }

    @Override
    protected void init() {
        w = Math.min(400, width - 12);
        h = Math.min(260, height - 10);
        left = (width - w) / 2;
        top = (height - h) / 2;
        int x = left + 8, bottom = top + h - 22;
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(left + w - 58, top + 6, 50, 14).build(UiButton::new));
        if (page.contains("none")) return;
        int tx = x;
        for (int i = 0; i < TABS.length; i++) {
            final int k = i;
            int tw = font.width(TABS[i]) + 16;
            UiButton b = (UiButton) Button.builder(Component.literal(TABS[i]), x0 -> { tab = k; rebuildWidgets(); }).bounds(tx, top + 26, tw, 14).build(UiButton::new);
            if (i == tab) b.primary();
            addRenderableWidget(b);
            tx += tw + 3;
        }
        words = null;
        switch (tab) {
            case 0 -> {
                if (page.contains("issue")) addRenderableWidget(UiButton.primary(Button.builder(Component.literal("Read today's paper"),
                    b -> { if (minecraft != null) { CompoundTag p = new CompoundTag(); p.put("issue", page.getCompound("issue")); minecraft.setScreen(new NewspaperScreen(p, this)); } })
                    .bounds(x, bottom, 120, 16)));
                addRenderableWidget(Button.builder(Component.literal("Buy a copy (" + page.getInt("fee") + "c)"), b -> send(act("buy"))).bounds(x + 124, bottom, 100, 16).build(UiButton::new));
            }
            case 1 -> {
                addRenderableWidget(Button.builder(Component.literal("On: " + TOPICS[topic][1]), b -> { topic = (topic + 1) % TOPICS.length; keepTyped(); rebuildWidgets(); })
                    .bounds(x, top + 72, 140, 16).build(UiButton::new));
                addRenderableWidget(Button.builder(Component.literal(inFavour ? "For it" : "Against it"), b -> { inFavour = !inFavour; keepTyped(); rebuildWidgets(); })
                    .bounds(x + 144, top + 72, 80, 16).build(UiButton::new));
                words = new EditBox(font, x, top + 112, w - 16, 16, Component.literal("Your letter"));
                words.setMaxLength(240);
                words.setValue(typed);
                words.setHint(Component.literal("Sir, I write to say...").withStyle(ChatFormatting.DARK_GRAY));
                addRenderableWidget(words);
                Button sendB = UiButton.primary(Button.builder(Component.literal("Send it to the editor"), b -> {
                    CompoundTag a = act("letter");
                    a.putString("topic", TOPICS[topic][0]);
                    a.putBoolean("for", inFavour);
                    a.putString("text", words.getValue());
                    typed = words.getValue();
                    send(a);
                }).bounds(x, bottom, 140, 16));
                sendB.active = !page.getBoolean("letterWaiting");
                addRenderableWidget(sendB);
            }
            case 2 -> {
                addRenderableWidget(Button.builder(Component.literal(KINDS[kind][1]), b -> { kind = (kind + 1) % KINDS.length; keepTyped(); rebuildWidgets(); })
                    .bounds(x, top + 72, 120, 16).build(UiButton::new));
                words = new EditBox(font, x + 124, top + 72, w - 16 - 124 - 84, 16, Component.literal("Your notice"));
                words.setMaxLength(120);
                words.setValue(typed);
                words.setHint(Component.literal("What, where, how much").withStyle(ChatFormatting.DARK_GRAY));
                addRenderableWidget(words);
                addRenderableWidget(UiButton.primary(Button.builder(Component.literal("Place (" + page.getInt("classifiedFee") + "c)"), b -> {
                    CompoundTag a = act("classified");
                    a.putString("kind", KINDS[kind][0]);
                    a.putString("text", words.getValue());
                    typed = words.getValue();
                    send(a);
                }).bounds(left + w - 88, top + 72, 80, 16)));
                ListTag shops = page.getList("shops", Tag.TAG_COMPOUND);
                int y = top + 118;
                for (int i = 0; i < Math.min(5, shops.size()); i++) {
                    CompoundTag s = shops.getCompound(i);
                    Button b = Button.builder(Component.literal(s.getBoolean("on") ? "In the paper" : "Advertise (" + page.getInt("adFee") + "c)"), x0 -> {
                        CompoundTag a = act("advert");
                        a.putString("key", s.getString("key"));
                        a.putString("name", s.getString("name"));
                        send(a);
                    }).bounds(left + w - 108, y, 100, 14).build(UiButton::new);
                    b.active = !s.getBoolean("on");
                    addRenderableWidget(b);
                    y += 17;
                }
            }
            case 3 -> {
                if (page.getBoolean("owner")) {
                    addRenderableWidget(Button.builder(Component.literal("Change its line"), b -> {
                        int i = java.util.Arrays.asList(PARTIES).indexOf(page.getString("lean"));
                        CompoundTag a = act("lean");
                        a.putString("party", PARTIES[(i + 1) % PARTIES.length]);
                        send(a);
                    }).bounds(x, bottom, 110, 16).build(UiButton::new));
                    addRenderableWidget(Button.builder(Component.literal("Price -1"), b -> { CompoundTag a = act("fee"); a.putInt("coins", page.getInt("fee") - 1); send(a); })
                        .bounds(x + 114, bottom, 60, 16).build(UiButton::new));
                    addRenderableWidget(Button.builder(Component.literal("Price +1"), b -> { CompoundTag a = act("fee"); a.putInt("coins", page.getInt("fee") + 1); send(a); })
                        .bounds(x + 178, bottom, 60, 16).build(UiButton::new));
                }
            }
            default -> { }
        }
    }

    private void keepTyped() {
        if (words != null) typed = words.getValue();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        UiStyle.shadow(g, left, top, w, h);
        UiStyle.panel(g, left, top, w, h);
        UiStyle.headerBand(g, left, top, w, 22);
        int x = left + 8, inner = w - 16;
        UiStyle.title(g, font, UiStyle.clip(font, page.contains("name") ? page.getString("name") : "The press, " + page.getString("town"), inner - 60), x, top + 7);
        if (page.contains("none")) {
            text(g, page.getString("none"), x, top + 40, inner, UiStyle.TEXT_MUTED);
            for (net.minecraft.client.gui.components.Renderable r : renderables) r.render(g, mx, my, pt);
            return;
        }
        int y = top + 48;
        switch (tab) {
            case 0 -> {
                CompoundTag i = page.getCompound("issue");
                if (i.isEmpty()) {
                    text(g, page.getString("short").isEmpty() ? "No issue yet: the first comes out in the morning."
                        : "No issue: the press is short of " + page.getString("short") + ".", x, y, inner, UiStyle.TEXT_MUTED);
                } else {
                    UiStyle.heading(g, font, "Day " + i.getLong("day") + ", issue " + i.getInt("issue"), x, y, inner);
                    y += 14;
                    for (FormattedCharSequence l : font.split(Component.literal(i.getString("headline")).withStyle(ChatFormatting.BOLD), inner)) {
                        g.drawString(font, l, x, y, UiStyle.TEXT, false);
                        y += 10;
                    }
                    y += 2;
                    y = text(g, i.getString("standfirst"), x, y, inner, UiStyle.TEXT_MUTED) + 6;
                    y = text(g, "“" + i.getString("leader") + "” — " + i.getString("editor"), x, y, inner, UiStyle.TEXT_FAINT) + 6;
                    text(g, i.getList("cols", Tag.TAG_COMPOUND).size() + " sections, " + i.getList("letters", Tag.TAG_COMPOUND).size() + " letters, "
                        + i.getList("ads", Tag.TAG_COMPOUND).size() + " adverts. " + page.getInt("sold") + " copies sold this morning.", x, y, inner, UiStyle.TEXT_FAINT);
                }
            }
            case 1 -> {
                text(g, "Write to " + (page.getString("editor").isEmpty() ? "the editor" : page.getString("editor")) + ". The paper " + page.getString("leanWords")
                    + ": it prints what agrees with it, what a citizen of standing writes, and now and then one for balance. A letter in print "
                    + "draws its readers a little your way, and counts toward your say in the town.", x, y - 4, inner, UiStyle.TEXT_MUTED);
                text(g, "Your words (240 letters at most):", x, top + 100, inner, UiStyle.TEXT_FAINT);
                if (page.getBoolean("letterWaiting")) text(g, "Your last letter is still on the editor's desk.", x, top + 134, inner, UiStyle.WARNING);
            }
            case 2 -> {
                text(g, "A classified runs three days. Goods for sale bring folk to your shop's door while it runs.", x, y - 4, inner, UiStyle.TEXT_MUTED);
                UiStyle.heading(g, font, "Adverts for your shops and firms (a week)", x, top + 102, inner);
                ListTag shops = page.getList("shops", Tag.TAG_COMPOUND);
                if (shops.isEmpty()) text(g, "You've no shop or firm in this town to advertise.", x, top + 120, inner, UiStyle.TEXT_FAINT);
                int sy = top + 121;
                for (int i = 0; i < Math.min(5, shops.size()); i++) {
                    g.drawString(font, UiStyle.clip(font, shops.getCompound(i).getString("name"), inner - 116), x, sy, UiStyle.TEXT, false);
                    sy += 17;
                }
            }
            case 3 -> {
                String[][] rows = {
                    { "Editor", page.getString("editor") }, { "Reporter", page.getString("reporter").isEmpty() ? "none yet" : page.getString("reporter") },
                    { "Its line", page.getString("leanWords") }, { "Price", page.getInt("fee") + "c a copy" },
                    { "Subscribers", page.getInt("circ") + (page.getInt("circ") == 1 ? " household" : " households") }, { "Sold this morning", page.getInt("sold") + " copies" },
                    { "Read by", page.getInt("readers") + " folk" }, { "Issues", String.valueOf(page.getInt("issues")) },
                    { "This week", page.getLong("week") + " copies, takings " + coins(page.getLong("revenue7")) + ", net " + coins(page.getLong("net7")) } };
                for (String[] r : rows) {
                    g.drawString(font, r[0], x, y, UiStyle.TEXT_MUTED, false);
                    g.drawString(font, UiStyle.clip(font, r[1], inner - 110), x + 110, y, UiStyle.TEXT, false);
                    y += 12;
                }
                if (!page.getString("short").isEmpty()) text(g, "Short of " + page.getString("short") + ".", x, y + 2, inner, UiStyle.DANGER);
            }
            default -> { }
        }
        if (page.contains("said")) {
            String s = page.getString("said");
            boolean bad = s.startsWith("!");
            text(g, bad ? s.substring(1) : s, x, top + h - 40, inner, bad ? UiStyle.DANGER : UiStyle.SUCCESS);
        }
        for (net.minecraft.client.gui.components.Renderable r : renderables) r.render(g, mx, my, pt);
    }

    private static String coins(long pence) {
        return String.format(java.util.Locale.ROOT, "%.2fc", pence / 100.0);
    }

    private int text(GuiGraphics g, String s, int x, int y, int w, int colour) {
        List<FormattedCharSequence> lines = font.split(Component.literal(s), w);
        for (FormattedCharSequence l : lines) {
            g.drawString(font, l, x, y, colour, false);
            y += 10;
        }
        return y;
    }
}
