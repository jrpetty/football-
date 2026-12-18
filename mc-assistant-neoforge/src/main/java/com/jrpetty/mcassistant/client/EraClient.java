package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.net.EraAskPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [eras] The client's side of the town's economy page: the button in the town's books' header that opens it (EraScreen),
 * its asks to the server, and the page coming back.
 */
public final class EraClient {

    private EraClient() {}

    @Nullable private static Screen openParent;
    private static boolean wantOpen;

    /** Open the economy page of this town (null: the nearest), over {@code parent}. */
    public static void open(@Nullable Screen parent, @Nullable UUID village) {
        if (Minecraft.getInstance().getConnection() == null) return;
        openParent = parent;
        wantOpen = true;
        Waiting.start("Opening the town's economy");
        CompoundTag args = new CompoundTag();
        if (village != null) args.putUUID("village", village);
        ask("page", args);
    }

    static void ask(String action, CompoundTag args) {
        if (Minecraft.getInstance().getConnection() == null) return;
        PacketDistributor.sendToServer(new EraAskPayload(action, args));
    }

    /** From the server (EraNetwork). */
    public static void heard(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof EraScreen s) {
            s.receive(t);
            return;
        }
        if (wantOpen) {
            wantOpen = false;
            EraScreen s = new EraScreen(openParent);
            s.receive(t);
            mc.setScreen(s);
        } else if (t.contains("said") && mc.player != null) {
            mc.player.displayClientMessage(Component.literal(t.getString("said")), true);
        }
    }

    // ------------------------------------------------------------------ the books' button

    /** The button's box, where it was last drawn (x, y, w, h; w 0: not drawn). */
    private static final int[] BOARD = new int[4];
    @Nullable private static UUID boardVillage;

    /** The era's word on a tile in the town's books' header, left of {@code right}, coloured by its road. Its left edge. */
    public static int boardButton(GuiGraphics g, Font font, int right, int y, int mx, int my, CompoundTag era) {
        if (era.isEmpty() || !era.getBoolean("tracked")) {
            BOARD[2] = 0;
            return right;
        }
        String word = era.getString("stage_words");
        int w = font.width(word) + 10, x = right - UiStyle.S1 - w;
        boolean over = mx >= x && mx < x + w && my >= y && my < y + 18;
        UiStyle.tile(g, x, y, w, 18, over ? UiStyle.State.HOVER : UiStyle.State.NORMAL);
        g.fill(x + 1, y + 15, x + w - 1, y + 17, fill(era));
        g.drawString(font, word, x + 5, y + 5, UiStyle.TEXT, false);
        BOARD[0] = x; BOARD[1] = y; BOARD[2] = w; BOARD[3] = 18;
        boardVillage = era.hasUUID("village") ? era.getUUID("village") : null;
        if (over) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            UiStyle.tooltip(g, font, era.getString("label") + ": " + era.getString("banner") + ". Click for the town's economy: its stages, what the next "
                + "wants, what is locked, and the plan board.", mx, my, 220);
            g.pose().popPose();
        }
        return x;
    }

    /** A click on the books' button: the economy page, Esc back to the books. */
    public static boolean boardClick(double mx, double my, Screen books) {
        if (BOARD[2] == 0 || mx < BOARD[0] || mx >= BOARD[0] + BOARD[2] || my < BOARD[1] || my >= BOARD[1] + BOARD[3]) return false;
        UiStyle.click();
        open(books, boardVillage);
        return true;
    }

    /** The era's colour: the market's gold, the collective's red, the commons' and barter's green. */
    static int fill(CompoundTag era) {
        String route = era.getString("route"), stage = era.getString("stage");
        if ("COLLECTIVE".equals(route)) return 0xFFC0503E;
        if ("MARKET".equals(route)) return "CAPITAL".equals(stage) ? 0xFF8E6A12 : 0xFFD3A02A;
        return "BARTER".equals(stage) ? 0xFF6E9A3A : 0xFF4E8A4A;
    }
}
