package com.jrpetty.mcassistant.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;

/**
 * [battle] The board's War room page (the town's books, Civic): the field as the War Banner shows it (the map with the
 * town's companies and the enemy's, the companies' state, the fight's news) and the town's past wars, a card each, any of
 * them opened for its after-action report (the same report as the War Banner's). Read only: orders are given with the
 * War Banner, which the page says.
 */
public final class WarRoomPage {

    private WarRoomPage() {}

    private static int report = -1;

    @Nullable
    public static List<Component> draw(GuiGraphics g, Font font, CompoundTag d, int x, int y, int w, int h, int scroll, int mx, int my, EarningsPage.Clicks clicks) {
        String tip = null;
        UiStyle.text(g, font, d.getString("status"), x, y, w, UiStyle.TEXT_MUTED);
        int top = y + 12;
        CompoundTag past = d.getCompound("past");
        ListTag wars = past.getList("wars", Tag.TAG_COMPOUND);
        if (report >= 0 && report < wars.size()) {
            boolean over = mx >= x && mx < x + 60 && my >= top && my < top + 16;
            UiStyle.button(g, font, "« Back", x, top, 60, 16, UiStyle.State.of(true, false, over));
            clicks.add(x, top, x + 60, top + 16, () -> report = -1);
            CompoundTag r = wars.getCompound(report);
            UiStyle.text(g, font, "After-action report: the war with " + r.getString("enemyName"), x + 66, top + 4, w - 66, UiStyle.TEXT);
            int ms = Math.min(w / 3, h - 40);
            WarBannerScreen.drawSnapshot(g, font, r.getCompound("map"), x, top + 20, ms);
            WarBannerScreen.drawKinds(g, font, r, x + ms + 6, top + 20, Math.max(80, w / 3 - 6), ms);
            int rx = x + ms + Math.max(86, w / 3) + 6, ry = top + 20, rw = x + w - rx;
            String[][] facts = {
                { "Outcome", r.getString("outcome") + (r.getString("terms").isEmpty() ? "" : ": " + r.getString("terms")) },
                { "Cause", r.getString("cause") },
                { "Lives", r.getInt("killed") + " killed, " + r.getInt("wounded") + " wounded; theirs " + r.getInt("killedThem") + ", " + r.getInt("woundedThem") },
                { "The fallen", WarBannerScreen.join(r.getList("fallen", Tag.TAG_STRING), "none") },
                { "Money", "spent " + r.getInt("spending") + "c, received " + r.getInt("received") + "c, paid " + r.getInt("paid") + "c" },
                { "Land", r.getString("land").isEmpty() ? "no change" : r.getString("land") },
                { "Heroes", WarBannerScreen.join(r.getList("heroes", Tag.TAG_STRING), "—") },
                { "Memorial", r.getString("memorial") } };
            for (String[] f : facts) {
                if (ry > y + h - 12) break;
                UiStyle.text(g, font, f[0] + ": " + (f[1].isEmpty() ? "—" : f[1]), rx, ry, rw, UiStyle.TEXT_MUTED);
                ry += 11;
            }
            ListTag tl = r.getList("timeline", Tag.TAG_STRING);
            int ty = top + 26 + ms;
            UiStyle.heading(g, font, "Timeline", x, ty, w);
            for (int k = 0; k < tl.size() && ty + 12 + k * 10 < y + h - 8; k++) UiStyle.text(g, font, tl.getString(k), x + 2, ty + 12 + k * 10, w - 4, UiStyle.TEXT_FAINT);
            return null;
        }
        int ms = Math.min(Math.max(120, w / 2 - 8), h - 70);
        String t = WarBannerScreen.drawMap(g, font, d, x, top, ms, null, mx, my);
        if (t != null) tip = t;
        int rx = x + ms + 8, rw = w - ms - 8;
        UiStyle.heading(g, font, "The fight's news", rx, top, rw);
        ListTag news = d.getList("news", Tag.TAG_STRING);
        int ny = top + 12;
        for (int k = 0; k < Math.min(5, news.size()); k++) UiStyle.text(g, font, "» " + news.getString(news.size() - 1 - k), rx, ny + k * 10, rw, k == 0 ? UiStyle.TEXT : UiStyle.TEXT_FAINT);
        if (news.isEmpty()) UiStyle.text(g, font, "Nothing yet.", rx, ny, rw, UiStyle.TEXT_FAINT);
        int py = ny + 56;
        UiStyle.heading(g, font, "Past wars", rx, py, rw);
        int cy = WarBannerScreen.drawTotals(g, font, past, rx, py + 12, rw);
        for (int k = 0; k < wars.size() && cy + 44 <= y + h; k++) {
            boolean over = mx >= rx && mx < rx + rw && my >= cy && my < cy + 44;
            WarBannerScreen.warCard(g, font, wars.getCompound(k), rx, cy, rw, 44, over);
            final int idx = k;
            clicks.add(rx, cy, rx + rw, cy + 44, () -> report = idx);
            if (over) tip = "Open the after-action report";
            cy += 46;
        }
        if (wars.isEmpty()) UiStyle.text(g, font, "No wars fought yet.", rx, cy, rw, UiStyle.TEXT_FAINT);
        return tip == null ? null : List.of(Component.literal(tip));
    }
}
