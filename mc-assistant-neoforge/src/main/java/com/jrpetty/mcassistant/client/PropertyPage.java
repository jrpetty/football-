package com.jrpetty.mcassistant.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * [orders17] The Property page of the town's books (CityScreen; the server's PropertyOffice.report): the buildings going up
 * for players (each with its progress, its expected day and what it waits on), the builders' queue and pace, what is for
 * sale and to let, the last sales, the folk landlords; and the button that opens the property office (PropertyScreen) to
 * order, sell, let or refit. Returns the button's box {x, y, w, h} for the screen's click zones.
 *
 * <p>[wpc-land] On the right, what land is worth where (LandValue.report): the town round its heart as a heat map, slate
 * where it is cheap, paper at the average, brick where it is dear, the houses on it (an owner's white, a folk landlord's
 * violet, a player's gold, the town's grey), the heart marked; the mouse over a house says its address, its worth and its
 * rent. Under it the scale, each quarter's median value and rent, and the dearest and cheapest lots.
 */
public final class PropertyPage {

    private PropertyPage() {}

    private static final int CHEAP = 0xFF4F6E96, AVERAGE = 0xFFE8DEC2, DEAR = 0xFFB4452A;
    private static final int[] KIND = { 0xFF9A9A9A, 0xFFF4F4F4, 0xFF8E5FC0, 0xFFE0A81E };

    @Nullable private static List<Component> tip;

    /** The mouse's words on the heat map this frame (CityScreen draws them last), or null. */
    @Nullable
    public static List<Component> tip() {
        return tip;
    }

    public static int[] draw(GuiGraphics g, Font font, CompoundTag t, int x, int y, int w, int h, int scroll, int mx, int my) {
        tip = null;
        CompoundTag land = t.getCompound("land");
        boolean map = land.getInt("side") > 0 && w >= 300;
        int side = map ? Math.max(90, Math.min(h - 70, w * 2 / 5)) : 0;
        int lw = map ? w - side - 12 : w;
        Ui.section(g, font, "Property: building orders, the register and the market", x, y, lw);
        String label = "Open the property office";
        int bw = font.width(label) + 12, bx = x + 2, by = y + 12;
        boolean over = mx >= bx && mx < bx + bw && my >= by && my < by + 14;
        UiStyle.button(g, font, label, bx, by, bw, 14, UiStyle.State.of(true, false, over));
        int ly = by + 18 - scroll;
        for (Tag l : t.getList("lines", Tag.TAG_STRING)) {
            String s = l.getAsString();
            boolean head = s.startsWith("#");
            if (head) s = s.substring(1);
            if (ly >= by + 16 && ly < y + h - 8) {
                if (head) g.drawString(font, Ui.clip(font, s, lw - 4), x + 2, ly, UiStyle.ACCENT, false);
                else g.drawString(font, Ui.clip(font, s, lw - 10), x + 8, ly, UiStyle.TEXT, false);
            }
            ly += head ? 12 : 10;
        }
        if (map) heat(g, font, land, x + lw + 12, y, side, h, mx, my);
        return new int[]{ bx, by, bw, 14 };
    }

    /** A colour on the scale: slate under the average, brick over it, paper at it. */
    static int scale(int pc) {
        if (pc <= 100) return blend(CHEAP, AVERAGE, Math.max(0, Math.min(1, (pc - 66) / 34F)));
        return blend(AVERAGE, DEAR, Math.max(0, Math.min(1, (pc - 100) / 50F)));
    }

    static int blend(int a, int b, float f) {
        int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return 0xFF000000 | Math.round(ar + (br - ar) * f) << 16 | Math.round(ag + (bg - ag) * f) << 8 | Math.round(ab + (bb - ab) * f);
    }

    private static void heat(GuiGraphics g, Font font, CompoundTag land, int x, int y, int side, int h, int mx, int my) {
        Ui.section(g, font, "What land is worth", x, y, side);
        int top = y + 12;
        int n = land.getInt("side");
        byte[] grid = land.getByteArray("grid");
        if (n <= 0 || grid.length < n * n) return;
        g.fill(x - 1, top - 1, x + side + 1, top + side + 1, Ui.EDGE);
        float cell = side / (float) n;
        for (int z = 0; z < n; z++) {
            for (int xx = 0; xx < n; xx++) {
                int pc = grid[z * n + xx] & 0xFF;
                int x0 = x + (int) (xx * cell), y0 = top + (int) (z * cell), x1 = x + (int) ((xx + 1) * cell), y1 = top + (int) ((z + 1) * cell);
                g.fill(x0, y0, Math.max(x0 + 1, x1), Math.max(y0 + 1, y1), scale(pc));
            }
        }
        // The heart.
        int cx = x + (int) ((n / 2 + 0.5F) * cell), cz = top + (int) ((n / 2 + 0.5F) * cell);
        g.fill(cx - 3, cz - 3, cx + 4, cz + 4, 0xFF000000);
        g.fill(cx - 2, cz - 2, cx + 3, cz + 3, 0xFFFFFFFF);
        g.fill(cx - 1, cz - 1, cx + 2, cz + 2, 0xFF000000);
        // The houses.
        for (Tag ht : land.getList("homes", Tag.TAG_COMPOUND)) {
            CompoundTag hm = (CompoundTag) ht;
            int hx = hm.getInt("x"), hz = hm.getInt("z");
            if (hx < 0 || hz < 0 || hx >= n || hz >= n) continue;
            int px = x + (int) ((hx + 0.5F) * cell), pz = top + (int) ((hz + 0.5F) * cell);
            int k = Math.max(0, Math.min(3, hm.getByte("kind")));
            g.fill(px - 2, pz - 2, px + 2, pz + 2, 0xFF1A1A1A);
            g.fill(px - 1, pz - 1, px + 1, pz + 1, KIND[k]);
            if (mx >= px - 3 && mx <= px + 3 && my >= pz - 3 && my <= pz + 3) {
                tip = List.of(Component.literal(hm.getString("tip")));
                g.renderOutline(px - 3, pz - 3, 6, 6, 0xFFFFFFFF);
            }
        }
        if (tip == null && mx >= x && mx < x + side && my >= top && my < top + side) {
            int gx = (int) ((mx - x) / cell), gz = (int) ((my - top) / cell);
            if (gx >= 0 && gz >= 0 && gx < n && gz < n) {
                int pc = grid[gz * n + gx] & 0xFF;
                int blocks = land.getInt("cell");
                tip = List.of(Component.literal(pc + " in the hundred of the town's average lot"),
                    Component.literal((gx - n / 2) * blocks + ", " + (gz - n / 2) * blocks + " blocks from the heart").withColor(0xA0A0A0));
            }
        }
        small(g, font, "N", x + side / 2 - 2, top + 2, 0xFF000000);
        // The scale.
        int sy = top + side + 4;
        for (int i = 0; i < side; i++) g.fill(x + i, sy, x + i + 1, sy + 4, scale(66 + Math.round(84F * i / Math.max(1, side - 1))));
        small(g, font, "cheap " + land.getInt("lo") + "%", x, sy + 6, Ui.MUTED);
        String dear = "dear " + land.getInt("hi") + "%";
        small(g, font, dear, x + side - (int) (font.width(dear) * 0.75F), sy + 6, Ui.MUTED);
        // The key.
        int ky = sy + 14;
        String[] words = { "town's", "owned", "let by folk", "a player's" };
        int kx = x;
        for (int i = 0; i < 4; i++) {
            g.fill(kx, ky + 1, kx + 4, ky + 5, 0xFF1A1A1A);
            g.fill(kx + 1, ky + 2, kx + 3, ky + 4, KIND[i]);
            small(g, font, words[i], kx + 6, ky, Ui.FAINT);
            kx += 8 + (int) (font.width(words[i]) * 0.75F) + 4;
        }
        // The quarters and the lots, as far as they fit.
        int qy = ky + 10;
        List<String> rows = new ArrayList<>();
        ListTag qs = land.getList("quarters", Tag.TAG_COMPOUND);
        if (!qs.isEmpty()) rows.add("#Median by quarter: worth, rent");
        for (Tag qt : qs) {
            CompoundTag q = (CompoundTag) qt;
            rows.add(capital(q.getString("name")) + ": " + q.getInt("value") + "%, " + (q.getInt("rent") > 0 ? q.getInt("rent") + "c a day" : "-") + " (" + q.getInt("homes") + ")");
        }
        ListTag lots = land.getList("lots", Tag.TAG_STRING);
        if (!lots.isEmpty()) rows.add("#Dearest and cheapest");
        for (Tag l : lots) rows.add(l.getAsString());
        if (!land.getString("cap").isEmpty()) rows.add("#" + land.getString("cap"));
        int max = (int) (side / 0.75F) - 4;
        for (String r : rows) {
            if (qy > y + h - 8) break;
            boolean head = r.startsWith("#");
            small(g, font, Ui.clip(font, head ? r.substring(1) : r, max), x, qy, head ? Ui.ACCENT : Ui.INK);
            qy += 8;
        }
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static void small(GuiGraphics g, Font font, String s, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, s, 0, 0, colour, false);
        g.pose().popPose();
    }
}
