package com.jrpetty.mcassistant.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * [business-books] The Businesses page of the town's books (CityScreen): every business in the town, a line each: who
 * owns it, how many work there, what it took this week and what it made or lost, its till; a click opens its books
 * (BusinessScreen). Under them, the town's coin counted to the penny (CoinCensus).
 */
public final class BusinessesPage {

    private BusinessesPage() {}

    @Nullable
    public static List<Component> draw(GuiGraphics g, Font font, CompoundTag t, int x, int y, int w, int h, int scroll, int mx, int my,
                                       EarningsPage.Clicks clicks) {
        Ui.section(g, font, "The town's businesses", x, y, w);
        int cy = y + 12;
        ListTag rows = t.getList("rows", Tag.TAG_COMPOUND);
        if (rows.isEmpty()) {
            for (net.minecraft.util.FormattedCharSequence line : TextCache.splitPlain(font,      // [ui] wrapped to the page
                    "None yet: a café, a shop, a tavern or a smithy built opens the first, owned by whoever puts up the money.", (int) ((w - 6) / 0.75F))) {
                TaxesPage.small(g, font, line, x + 2, cy, Ui.FAINT);
                cy += 9;
            }
            return null;
        }
        int[] cols = { 0, w * 30 / 100, w * 55 / 100, w * 64 / 100, w * 76 / 100, w * 88 / 100 };
        String[] heads = { "Business", "Owner", "Staff", "Week took", "Week net", "Till" };
        for (int i = 0; i < heads.length; i++) TaxesPage.small(g, font, heads[i], x + 2 + cols[i], cy, Ui.FAINT);
        cy += 10;
        List<Component> tip = null;
        for (int i = Math.max(0, scroll); i < rows.size() && cy < y + h - 22; i++) {
            CompoundTag r = rows.getCompound(i);
            boolean over = mx >= x && mx < x + w && my >= cy - 1 && my < cy + 9;
            if (over) {
                g.fill(x, cy - 1, x + w, cy + 8, UiStyle.TILE_HOVER);
                List<Component> lines = new java.util.ArrayList<>(List.of(Component.literal(r.getString("name") + ": " + r.getString("type")),
                    Component.literal("Since it opened: took " + p(r.getLong("revAll")) + ", net " + p(r.getLong("netAll")))));
                if (!r.getString("hours").isEmpty()) lines.add(Component.literal("Open " + r.getString("hours")));   // [featlife]
                // [econ-1b] A firm its own folk opened: how it stands, its share of its market, why it closed.
                if (r.contains("status")) lines.add(Component.literal(cap(r.getString("status")) + String.format(java.util.Locale.ROOT, ", %.0f%% of its market", r.getDouble("share") * 100)));
                if (!r.getString("why").isEmpty()) lines.add(Component.literal("Closed: " + r.getString("why")));
                // [biz7] what it sells, the share of each sale it keeps, which way it is going, and why
                if (!r.getString("wares").isEmpty()) lines.add(Component.literal("Sells mostly " + r.getString("wares").toLowerCase(Locale.ROOT)
                    + (r.contains("margin") && r.getInt("margin") >= 0 ? ", keeping " + r.getInt("margin") + "% of each sale" : "")));
                if (r.contains("trend") && r.getInt("trend") != 0) lines.add(Component.literal((r.getInt("trend") > 0 ? "Doing better" : "Doing worse") + " than last week (net "
                    + p(r.getLong("netPrev")) + ")"));
                if (!r.getString("line").isEmpty()) lines.add(Component.literal("Why: " + r.getString("line")));
                if (r.getBoolean("townAccount")) lines.add(Component.literal("Its takings go to the town's treasury (" + p(r.getLong("treasury")) + "): no till of its own"));
                lines.add(Component.literal("Click for its books"));
                tip = lines;
            }
            TaxesPage.small(g, font, Ui.clip(font, r.getString("name") + (r.getBoolean("open") ? (r.contains("status") ? " (" + r.getString("status") + ")" : "") : " (" + (r.contains("status") ? r.getString("status") : "closed") + ")"), (int) ((cols[1] - 4) / 0.75F)), x + 2, cy, Ui.INK);
            TaxesPage.small(g, font, Ui.clip(font, r.getBoolean("town") ? "the town" : r.getString("owner"), (int) ((cols[2] - cols[1] - 4) / 0.75F)), x + 2 + cols[1], cy,
                r.getBoolean("town") ? UiStyle.INFO : Ui.MUTED);
            TaxesPage.small(g, font, Integer.toString(r.getInt("staff")), x + 2 + cols[2], cy, Ui.MUTED);
            TaxesPage.small(g, font, p(r.getLong("rev7")), x + 2 + cols[3], cy, Ui.INK);
            long net = r.getLong("net7");
            int trend = r.getInt("trend");                                  // [biz7] which way it is going
            TaxesPage.small(g, font, p(net) + (trend > 0 ? " \u25B2" : trend < 0 ? " \u25BC" : ""), x + 2 + cols[4], cy, net >= 0 ? Ui.GOOD : Ui.BAD);
            // [lifefix] A town business: the town's account (its takings go to the treasury), not the whole treasury on every row.
            TaxesPage.small(g, font, r.getBoolean("mirror") ? "own books" : r.getBoolean("townAccount") ? "town's account" : p(r.getLong("till")), x + 2 + cols[5], cy,
                r.getBoolean("townAccount") ? UiStyle.INFO : Ui.MUTED);
            String id = r.getString("id");
            clicks.add(x, cy - 1, x + w, cy + 9, () -> {
                var mc = Minecraft.getInstance();
                if (mc.player != null) com.jrpetty.mcassistant.net.LifeNetwork.command("village business books " + BusinessScreen.quoted(id));   // [player15] not as chat
                UiStyle.click();
            });
            cy += 10;
        }
        String census = t.getString("census");
        if (!census.isEmpty()) TaxesPage.small(g, font, Ui.clip(font, "The town's coin: " + census, (int) ((w - 4) / 0.75F)), x + 2, y + h - 10, Ui.FAINT);
        return tip;
    }

    private static String p(long pence) {
        return String.format(Locale.ROOT, "%,.2fc", pence / 100.0);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
