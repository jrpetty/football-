package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.net.StallActionPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A market stall of your own (entity/PlayerStalls), on a page: what is in its barrel, a kind a row, with
 * a price for a lot of each that you type in and the village's going price beside it (and how the folk
 * will take your price: a bargain, fair, dear, too dear); the till, with a button to take it; the week's
 * takings; the last sales, who bought what and for how much; and what the folk turned down as too dear, or [uses16] as no use
 * to them and why. A button turns the wares over to what the town needs now (entity/ItemUses), and the most they'd pay.
 * Its rent, another week, or giving it up. A stall to let shows its rent and a button to take it.
 *
 * <p>Laid out to the room there is: as many rows of wares as fit (a page at a time, with arrows), down to
 * a GUI scale that leaves the screen 240 high.
 */
public class StallScreen extends Screen {

    private static final int PAD = 8, ROW_H = 14, HEAD = 28, TABLE_Y = 84, SALES_LINES = 3;
    /** Where each column of the wares starts, from the panel's inner edge. */
    private static final int C_COUNT = 124, C_LOT = 160, C_PRICE = 188, C_GOING = 236, C_SOLD = 274, C_NOTE = 316;

    private CompoundTag data;
    private int left, top, w, h, rows = 1, page;
    /** Prices typed and not yet sent, by ware. */
    private final Map<String, String> edits = new HashMap<>();
    private boolean confirmGiveUp;
    /** [uses16] The wares' list turned over to what the town needs now (to stock usefully). */
    private boolean needs;

    public StallScreen(CompoundTag data) {
        super(Component.literal("Market stall"));
        this.data = data;
    }

    /** The server's answer: open the stall's page, or bring the open one up to date. */
    public static void show(CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.screen instanceof StallScreen open && open.sameStall(data)) {
            open.data = data;
            open.confirmGiveUp = false;
            open.rebuildWidgets();
            return;
        }
        mc.setScreen(new StallScreen(data));
    }

    private boolean sameStall(CompoundTag d) {
        return d.getInt("x") == data.getInt("x") && d.getInt("y") == data.getInt("y") && d.getInt("z") == data.getInt("z");
    }

    private String mode() {
        return data.getString("mode");
    }

    private List<CompoundTag> wares() {
        List<CompoundTag> out = new ArrayList<>();
        ListTag l = data.getList("wares", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) out.add(l.getCompound(i));
        return out;
    }

    private int pages() {
        return Math.max(1, (wares().size() + rows - 1) / rows);
    }

    /** The top of the buttons along the foot. */
    private int buttonsY() {
        return top + h - PAD - 18;
    }

    /** The top of the books (the last sales, the turnings-down), over the buttons. */
    private int booksY() {
        return buttonsY() - 4 - 11 - SALES_LINES * 9;
    }

    @Override
    protected void init() {
        this.w = Math.min(404, this.width - 8);
        this.h = Math.min(268, this.height - 8);
        this.left = (this.width - w) / 2;
        this.top = (this.height - h) / 2;
        this.rows = Math.max(2, (booksY() - 6 - (top + TABLE_Y)) / ROW_H);
        if (page >= pages()) page = 0;
        int x = left + PAD, inner = w - PAD * 2;
        int by = buttonsY();
        String mode = mode();
        int rent = data.getInt("rent");
        if (mode.equals("let")) {
            Button take = Button.builder(Component.literal("Rent it — " + rent + " coins a week"), b -> send("rent", new CompoundTag()))
                .bounds(x, by, inner - 96 - 118, 18).build(UiButton::new);
            addRenderableWidget(needsToggle(left + w - PAD - 90 - 4 - 114, by, 114, 18));   // [uses16]
            ((UiButton) take).primary();                                    // [screens13] the house look
            take.active = data.getInt("coins") >= rent;
            addRenderableWidget(take);
            addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(left + w - PAD - 90, by, 90, 18).build(UiButton::new));
            return;
        }
        boolean own = mode.equals("own");
        // The prices, a box a row on this page.
        if (own && !needs) {
            List<CompoundTag> list = wares();
            for (int i = page * rows; i < Math.min(list.size(), (page + 1) * rows); i++) {
                CompoundTag ware = list.get(i);
                String key = ware.getString("key");
                int ry = top + TABLE_Y + (i - page * rows) * ROW_H;
                EditBox box = new EditBox(font, x + C_PRICE, ry, 40, 12, Component.literal("Price for " + ware.getString("name")));
                box.setMaxLength(4);
                box.setFilter(s -> s.matches("\\d{0,4}"));
                box.setValue(edits.containsKey(key) ? edits.get(key) : ware.getBoolean("set") ? Integer.toString(ware.getInt("price")) : "");
                box.setHint(Component.literal(Integer.toString(ware.getInt("going"))).withStyle(ChatFormatting.DARK_GRAY));
                box.setResponder(s -> edits.put(key, s));
                addRenderableWidget(box);
            }
        }
        addRenderableWidget(needsToggle(left + w - PAD - 60 - 114, top + TABLE_Y - 21, 114, 12));   // [uses16]
        if (pages() > 1 && !needs) {
            int px = left + w - PAD - 34;
            addRenderableWidget(Button.builder(Component.literal("‹"), b -> { page = (page + pages() - 1) % pages(); rebuildWidgets(); })
                .bounds(px, top + TABLE_Y - 21, 16, 12).build(UiButton::new));
            addRenderableWidget(Button.builder(Component.literal("›"), b -> { page = (page + 1) % pages(); rebuildWidgets(); })
                .bounds(px + 18, top + TABLE_Y - 21, 16, 12).build(UiButton::new));
        }
        if (mode.equals("view")) {
            addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(left + w - PAD - 90, by, 90, 18).build(UiButton::new));
            return;
        }
        // The till.
        int till = data.getInt("till");
        Button tillButton = Button.builder(Component.literal(till > 0 ? "Take the till" : "Till empty"), b -> send("till", new CompoundTag()))
            .bounds(left + w - PAD - 92 - UiStyle.S1, top + HEAD + 8, 92, 16).build(UiButton::new);
        tillButton.active = till > 0;
        addRenderableWidget(tillButton);
        int bw = (inner - 3 * 4) / 4;
        if (own) {
            addRenderableWidget(UiButton.primary(Button.builder(Component.literal("Save prices"), b -> savePrices()).bounds(x, by, bw, 18)));
        } else {
            addRenderableWidget(UiButton.primary(Button.builder(Component.literal("Take my goods"), b -> send("goods", new CompoundTag())).bounds(x, by, bw, 18)));
        }
        Button pay = Button.builder(Component.literal((own ? "Pay a week (" : "Rent again (") + rent + "c)"), b -> send("rent", new CompoundTag()))
            .bounds(x + bw + 4, by, bw, 18).build(UiButton::new);
        pay.active = data.getInt("coins") >= rent;
        addRenderableWidget(pay);
        addRenderableWidget(Button.builder(Component.literal(confirmGiveUp ? "Sure? Give it up" : "Give it up"), b -> {
            if (!confirmGiveUp) {
                confirmGiveUp = true;
                rebuildWidgets();
                return;
            }
            send("giveup", new CompoundTag());
        }).bounds(x + 2 * (bw + 4), by, bw, 18).build(UiButton::new));
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(x + 3 * (bw + 4), by, bw, 18).build(UiButton::new));
    }

    /** [uses16] The button between the stall's wares and what the town needs. */
    private Button needsToggle(int bx, int by, int bw, int bh) {
        return Button.builder(Component.literal(needs ? "Back to the stall" : "What the town needs"), b -> { needs = !needs; rebuildWidgets(); })
            .bounds(bx, by, bw, bh).build(UiButton::new);
    }

    private void savePrices() {
        if (edits.isEmpty()) return;
        CompoundTag prices = new CompoundTag();
        for (Map.Entry<String, String> e : edits.entrySet()) {
            String v = e.getValue().trim();
            prices.putInt(e.getKey(), v.isEmpty() ? -1 : Integer.parseInt(v));
        }
        edits.clear();
        CompoundTag args = new CompoundTag();
        args.put("prices", prices);
        send("prices", args);
    }

    private void send(String action, CompoundTag args) {
        args.putInt("x", data.getInt("x"));
        args.putInt("y", data.getInt("y"));
        args.putInt("z", data.getInt("z"));
        PacketDistributor.sendToServer(new StallActionPayload(action, args));
    }

    @Override
    public void onClose() {
        if (mode().equals("own")) savePrices();                     // what was typed is kept
        super.onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && !edits.isEmpty()) {           // Enter: the prices sent
            savePrices();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (pages() > 1 && dy != 0) {
            page = Math.floorMod(page - (int) Math.signum(dy), pages());
            rebuildWidgets();
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ drawing

    /** Everything of the screen's own, under the widgets (the menu blur runs in super.renderBackground:
     *  see NameScreen). */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        UiStyle.shadow(g, left, top, w, h);                                  // [screens13] the house panel and header band
        UiStyle.panel(g, left, top, w, h);
        UiStyle.headerBand(g, left, top, w, HEAD - 2);
        int x = left + PAD, inner = w - PAD * 2;
        String mode = mode();
        String village = data.getString("village");
        if (mode.equals("let")) {
            if (needs) {                                                       // [uses16] what to stock it with, before renting it
                UiStyle.title(g, font, Ui.clip(font, "A stall to let — " + village, inner), x, top + 7);
                drawNeeds(g, x, top + HEAD + 20, inner, buttonsY() - 6, mouseX, mouseY);
            } else drawLet(g, x, inner, village);
            return;
        }
        String owner = data.getString("owner");
        String head = owner + "'s stall";
        UiStyle.title(g, font, UiStyle.clip(font, head, inner - 130), x, top + 7);
        int hw = Math.min(UiStyle.titleWidth(font, head), inner - 130);
        UiStyle.text(g, font, "\u00b7 " + village, x + hw + 4, top + 7, inner - 136 - hw, UiStyle.TEXT_FAINT);
        String state = data.getString("state");
        long day = data.getLong("day"), paidTill = data.getLong("paidTill");
        String pill = switch (state) {
            case "open" -> paidTill <= day ? "Paid to today" : "Paid to day " + paidTill + " (" + (paidTill - day) + "d)";
            case "due" -> "Shut: rent due";
            case "held" -> "Given back";
            default -> "";
        };
        int pc = state.equals("open") ? UiStyle.SUCCESS_FILL : state.equals("due") ? UiStyle.WARNING_FILL : UiStyle.DANGER_FILL;
        if (!pill.isEmpty()) UiStyle.badge(g, font, pill, left + w - PAD - font.width(pill) - 6, top + 6, pc);
        // The till and the week, on a card.
        UiStyle.card(g, x - 2, top + HEAD + 2, inner + 2, 33, 0);
        int till = data.getInt("till");
        g.drawString(font, "Till: " + UiStyle.coins(till) + (till > 0 ? "" : " (empty)"), x + 2, top + HEAD + 6, till > 0 ? UiStyle.SUCCESS : UiStyle.TEXT_MUTED, false);
        int md = data.getInt("marketIn");
        String week = "This week " + data.getInt("sold7") + " sold for " + data.getInt("coin7") + "c (today " + data.getInt("soldToday")
            + " for " + data.getInt("coinToday") + "c) · in all " + data.getInt("takenAll") + "c";
        small(g, Ui.clip(font, week, (int) ((inner - 104) / 0.75)), x + 2, top + HEAD + 18, UiStyle.TEXT_MUTED);
        String when = (md == 0 ? "Market day today: the folk are out buying." : "Market day in " + md + (md == 1 ? " day." : " days."))
            + " Rent " + data.getInt("rent") + "c a week; you have " + data.getInt("coins") + "c.";
        if (mode.equals("held")) when = "Given back: your goods are kept in its barrel for you. Take them, or rent it again.";
        small(g, Ui.clip(font, when, (int) ((inner - 104) / 0.75)), x + 2, top + HEAD + 26, mode.equals("held") ? UiStyle.WARNING : UiStyle.TEXT_MUTED);
        // The wares.
        boolean own = mode.equals("own");
        if (needs) {                                                           // [uses16]
            drawNeeds(g, x, top + TABLE_Y - 8, inner, booksY() - 6, mouseX, mouseY);
            drawBooks(g, x, inner);
            return;
        }
        UiStyle.heading(g, font, own ? "Your stock, and your price for a lot" : "In the stall", x, top + TABLE_Y - 19, inner - 180);
        if (data.getBoolean("worn")) small(g, "(worn things don't sell)", x + C_SOLD, top + TABLE_Y - 19, UiStyle.WARNING);
        int hy = top + TABLE_Y - 9;
        small(g, "In it", x + C_COUNT, hy, Ui.FAINT);
        small(g, "Lot", x + C_LOT, hy, Ui.FAINT);
        small(g, "Price", x + C_PRICE, hy, Ui.FAINT);
        small(g, "Going", x + C_GOING, hy, Ui.FAINT);
        small(g, "Sold 7d", x + C_SOLD, hy, Ui.FAINT);
        small(g, "The folk", x + C_NOTE, hy, Ui.FAINT);
        List<CompoundTag> list = wares();
        UiStyle.well(g, x - 3, top + TABLE_Y - 2, inner + 4, rows * ROW_H + 2, UiStyle.PAGE);   // [screens13] the list, recessed
        for (int i = page * rows; i < Math.min(list.size(), (page + 1) * rows); i++) {
            CompoundTag ware = list.get(i);
            int ry = top + TABLE_Y + (i - page * rows) * ROW_H;
            boolean over = mouseX >= x && mouseX < x + inner && mouseY >= ry - 1 && mouseY < ry + ROW_H - 1;
            g.fill(x - 2, ry - 1, x + inner, ry + ROW_H - 1, over ? UiStyle.TILE_HOVER : (i % 2 == 0 ? UiStyle.CARD : UiStyle.PAGE));
            ItemStack icon = stackOf(ware.getString("item"), ware.getBoolean("ench"));
            if (!icon.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(x, ry - 1, 0);
                g.pose().scale(0.8F, 0.8F, 1F);
                g.renderItem(icon, 0, 0);
                g.pose().popPose();
            }
            g.drawString(font, Ui.clip(font, ware.getString("name"), C_COUNT - 20), x + 15, ry + 2, Ui.INK, false);
            int count = ware.getInt("count");
            g.drawString(font, count == 0 ? "out" : Integer.toString(count), x + C_COUNT, ry + 2, count == 0 ? Ui.BAD : Ui.INK, false);
            g.drawString(font, "×" + ware.getInt("lot"), x + C_LOT, ry + 2, Ui.MUTED, false);
            int going = ware.getInt("going");
            int price = price(ware);
            if (!own) g.drawString(font, price > 0 ? price + "c" : "—", x + C_PRICE, ry + 2, Ui.INK, false);
            g.drawString(font, going > 0 ? going + "c" : "—", x + C_GOING, ry + 2, Ui.MUTED, false);
            g.drawString(font, ware.getInt("sold7") > 0 ? Integer.toString(ware.getInt("sold7")) : "—", x + C_SOLD, ry + 2, Ui.INK, false);
            Judged judged = judge(price, going);
            CompoundTag use = ware.getCompound("use");                            // [uses16] nobody here has a use for it
            if (use.contains("useful") && !use.getBoolean("useful")) judged = use.getString("why").contains("can't afford")
                ? new Judged("needed, can't pay", Ui.WARN) : new Judged("nobody needs it", Ui.BAD);
            small(g, Ui.clip(font, judged.words(), (int) ((inner - C_NOTE) / 0.75)), x + C_NOTE, ry + 3, judged.colour());
        }
        if (list.isEmpty()) {
            UiStyle.empty(g, font, "Nothing in the stall yet", own ? "Right-click its barrel to fill it; crouch and right-click for this screen." : "Its keeper has put nothing out.",
                x - 3, top + TABLE_Y - 2, inner + 4, rows * ROW_H + 2);
        }
        if (pages() > 1) small(g, (page + 1) + "/" + pages(), left + w - PAD - 54, top + TABLE_Y - 18, UiStyle.TEXT_FAINT);
        drawBooks(g, x, inner);
    }

    /** The books: the last sales, and what was turned down, as too dear or [uses16] as no use, and why. */
    private void drawBooks(GuiGraphics g, int x, int inner) {
        int sy = booksY();
        int half = (inner - 8) / 2;
        UiStyle.heading(g, font, "Sold", x, sy, half);
        UiStyle.heading(g, font, "Turned down", x + half + 8, sy, half);
        ListTag sales = data.getList("sales", Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(SALES_LINES, sales.size()); i++) {
            CompoundTag s = sales.getCompound(i);
            String line = "Day " + s.getLong("day") + ": " + s.getString("who") + ", " + s.getInt("count") + " " + s.getString("what")
                + ", " + s.getInt("price") + "c";
            small(g, Ui.clip(font, line, (int) (half / 0.75)), x, sy + 11 + i * 9, Ui.INK);
        }
        if (sales.isEmpty()) small(g, "Nothing sold yet.", x, sy + 11, UiStyle.TEXT_FAINT);
        ListTag dear = data.getList("dear", Tag.TAG_COMPOUND);
        ListTag refused = data.getList("refused", Tag.TAG_COMPOUND);
        int n = 0;
        for (int i = 0; i < dear.size() && n < SALES_LINES; i++, n++) {
            CompoundTag d = dear.getCompound(i);
            String line = d.getString("who") + ": " + d.getInt("price") + "c for " + d.getString("what") + ", too dear (going " + d.getInt("going") + "c)";
            small(g, Ui.clip(font, line, (int) (half / 0.75)), x + half + 8, sy + 11 + n * 9, UiStyle.WARNING);
        }
        for (int i = 0; i < refused.size() && n < SALES_LINES; i++, n++) {    // [uses16] no use to it, and why
            CompoundTag d = refused.getCompound(i);
            String line = d.getString("who") + ", " + d.getString("what") + ": \u201c" + d.getString("why") + "\u201d";
            small(g, Ui.clip(font, line, (int) (half / 0.75)), x + half + 8, sy + 11 + n * 9, UiStyle.TEXT_MUTED);
        }
        if (dear.isEmpty() && refused.isEmpty()) small(g, "Nobody's turned anything down.", x + half + 8, sy + 11, UiStyle.TEXT_FAINT);
    }

    /** [uses16] What the town's folk, households, firms and departments want now, and the most they'd pay: what to stock. */
    private void drawNeeds(GuiGraphics g, int x, int y, int inner, int bottom, int mouseX, int mouseY) {
        UiStyle.heading(g, font, "What the town needs now, and would pay", x, y - 11, inner - 180);
        ListTag list = data.getList("needs", Tag.TAG_COMPOUND);
        small(g, "Thing", x + 15, y, Ui.FAINT);
        small(g, "Folk", x + 120, y, Ui.FAINT);
        small(g, "How many", x + 146, y, Ui.FAINT);
        small(g, "Pays up to", x + 186, y, Ui.FAINT);
        small(g, "Why", x + 236, y, Ui.FAINT);
        int top0 = y + 10, fit = Math.max(1, (bottom - top0) / ROW_H);
        UiStyle.well(g, x - 3, top0 - 2, inner + 4, fit * ROW_H + 2, UiStyle.PAGE);
        if (list.isEmpty()) {
            UiStyle.empty(g, font, "Nobody needs anything just now", "The folk have what they use; look again in a day or two.",
                x - 3, top0 - 2, inner + 4, fit * ROW_H + 2);
            return;
        }
        for (int i = 0; i < Math.min(list.size(), fit); i++) {
            CompoundTag nd = list.getCompound(i);
            int ry = top0 + i * ROW_H;
            boolean over = mouseX >= x && mouseX < x + inner && mouseY >= ry - 1 && mouseY < ry + ROW_H - 1;
            g.fill(x - 2, ry - 1, x + inner, ry + ROW_H - 1, over ? UiStyle.TILE_HOVER : (i % 2 == 0 ? UiStyle.CARD : UiStyle.PAGE));
            ItemStack icon = stackOf(nd.getString("item"), false);
            if (!icon.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(x, ry - 1, 0);
                g.pose().scale(0.8F, 0.8F, 1F);
                g.renderItem(icon, 0, 0);
                g.pose().popPose();
            }
            String name = nd.getString("name");
            g.drawString(font, Ui.clip(font, name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1), 102), x + 15, ry + 2, Ui.INK, false);
            g.drawString(font, Integer.toString(nd.getInt("folk")), x + 120, ry + 2, Ui.INK, false);
            g.drawString(font, Integer.toString(nd.getInt("qty")), x + 146, ry + 2, Ui.INK, false);
            g.drawString(font, nd.getInt("most") + "c each", x + 186, ry + 2, UiStyle.SUCCESS, false);
            small(g, Ui.clip(font, nd.getString("why"), (int) ((inner - 236) / 0.75)), x + 236, ry + 3,
                nd.getDouble("urgency") >= 0.7 ? UiStyle.WARNING : UiStyle.TEXT_MUTED);
        }
        if (list.size() > fit) small(g, "and " + (list.size() - fit) + " more: the city books' Shops page has them all", x, top0 + fit * ROW_H + 1, UiStyle.TEXT_FAINT);
    }

    private void drawLet(GuiGraphics g, int x, int inner, String village) {
        UiStyle.title(g, font, Ui.clip(font, "A stall to let — " + village, inner), x, top + 7);
        int rent = data.getInt("rent"), coins = data.getInt("coins"), md = data.getInt("marketIn");
        String[] lines = {
            "A stall of your own on the square: " + rent + " coins a week, paid to the village's treasury. You have " + coins + ".",
            "Fill its barrel with whatever you'd sell, then crouch and right-click it (or its sign) to set a price for a lot of each "
                + "thing, the village's going price beside each.",
            "The folk buy from it with their own coin, into your till: on market day (" + (md == 0 ? "today" : "in " + md + (md == 1 ? " day" : " days"))
                + "), and whenever one has a real use for what you have: the tool of their trade, armour for the watch, food when the "
                + "larder's low, a light or a chest their home still wants, a remedy when they're ill, seed for bare furrows, makings for a "
                + "workshop. Only as many as they need, and nothing they have no use for. \"What the town needs\" shows what they'd buy now. "
                + "The thrifty want it under the going price; the well-off pay a little over; nobody half as much again.",
            "When the rent runs out it shuts; three days on it's given back, your goods kept in it for you. Nothing is lost."
        };
        int y = top + HEAD + 6, bottom = buttonsY() - 4;
        for (String line : lines) {
            for (FormattedCharSequence part : TextCache.split(font, line, (int) (inner / 0.85))) {
                if (y > bottom - 8) break;
                g.pose().pushPose();
                g.pose().translate(x, y, 0);
                g.pose().scale(0.85F, 0.85F, 1F);
                g.drawString(font, part, 0, 0, Ui.INK, false);
                g.pose().popPose();
                y += 9;
            }
            y += 4;
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (mode().equals("let") || needs) return;
        // The row under the mouse: how the folk will take its price.
        int x = left + PAD;
        List<CompoundTag> list = wares();
        for (int i = page * rows; i < Math.min(list.size(), (page + 1) * rows); i++) {
            int ry = top + TABLE_Y + (i - page * rows) * ROW_H;
            if (mouseX < x || mouseX >= x + C_PRICE || mouseY < ry - 1 || mouseY >= ry + ROW_H - 1) continue;
            CompoundTag ware = list.get(i);
            int going = ware.getInt("going"), price = price(ware), lot = ware.getInt("lot");
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal(ware.getString("name") + (lot > 1 ? ", by the " + lot : "")));
            if (going <= 0) {
                tip.add(Component.literal("Nobody here deals in it, and nobody has a use for it."));
            } else {
                tip.add(Component.literal("Going price " + going + "c a lot: what the village's own counter asks today."));
                tip.add(Component.literal("The thrifty pay up to " + Math.max(1, (int) Math.floor(going * 0.9 + 1e-9)) + "c; most folk " + going
                    + "c; the comfortable " + Math.max(going, (int) Math.floor(going * 1.1 + 1e-9)) + "c; the well-off "
                    + Math.max(going, (int) Math.floor(going * 1.25 + 1e-9)) + "c; nobody over " + Math.max(going, (int) Math.floor(going * 1.5 + 1e-9)) + "c."));
                tip.add(Component.literal("If the village has it itself, nobody pays more than it asks."));
                tip.add(Component.literal(price <= 0 ? "Kept back: not for sale." : "Yours: " + price + "c" + (ware.getBoolean("set") ? "" : " (the going price)")));
            }
            if (ware.getInt("sold7") > 0) tip.add(Component.literal("Sold " + ware.getInt("sold7") + " this week for " + ware.getInt("coin7") + "c."));
            CompoundTag use = ware.getCompound("use");                            // [uses16] who would buy it, and why
            if (use.contains("useful")) {
                tip.add(Component.literal("What it's for: " + use.getString("uses") + "."));
                tip.add(Component.literal(use.getBoolean("useful") ? "Who'd buy it: " + use.getString("line") + "; up to " + use.getInt("most") + "c each, "
                    + use.getInt("wantQty") + " wanted in all." : use.getString("line") + "."));
            }
            UiStyle.componentTooltip(g, font, tip, mouseX, mouseY);   // [ui] wrapped once, to its room
            break;
        }
    }

    /** The price a row stands at: what is typed, else the stall's (the going price if none was set). */
    private int price(CompoundTag ware) {
        String typed = edits.get(ware.getString("key"));
        if (typed == null) return ware.getInt("price");
        if (typed.isBlank()) return ware.getInt("going");
        try {
            return Integer.parseInt(typed.trim());
        } catch (NumberFormatException e) {
            return ware.getInt("price");
        }
    }

    /** How the folk will take a price, in a word or two, and its colour. */
    private record Judged(String words, int colour) {}

    /** A bargain, fair, a little dear, dear, too dear: as PlayerStalls.willing weighs it. */
    private static Judged judge(int price, int going) {
        if (going <= 0) return new Judged("nobody buys it here", Ui.MUTED);
        if (price <= 0) return new Judged("kept back", Ui.MUTED);
        if (price <= Math.max(1, (int) Math.floor(going * 0.9 + 1e-9)) && price < going) return new Judged("a bargain: all buy", Ui.GOOD);
        if (price <= going) return new Judged("fair", Ui.GOOD);
        if (price <= Math.floor(going * 1.1 + 1e-9)) return new Judged("a little dear", Ui.WARN);
        if (price <= Math.floor(going * 1.25 + 1e-9)) return new Judged("dear: the well-off", Ui.WARN);
        if (price <= Math.floor(going * 1.5 + 1e-9)) return new Judged("dear: the rich only", Ui.WARN);
        return new Judged("too dear: nobody", Ui.BAD);
    }

    private static ItemStack stackOf(String id, boolean glint) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return ItemStack.EMPTY;
        ItemStack s = new ItemStack(BuiltInRegistries.ITEM.get(rl));
        if (glint && !s.isEmpty()) s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return s;
    }

    private void small(GuiGraphics g, String s, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, s, 0, 0, colour, false);
        g.pose().popPose();
    }
}
