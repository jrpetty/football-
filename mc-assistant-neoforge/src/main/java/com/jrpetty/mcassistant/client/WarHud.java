package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.UiConfig;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [battle] The war HUD: a bar at the top of the screen while you are near a battle or a siege (the server's BattleHud says
 * when), sliding in and out. Each side in its colours with its crest: its army and town, its commander's face and name,
 * a bar of its men standing out of those mustered that drains as they fall, its killed, wounded and taken ticking up, its
 * worth in coin, its morale (a meter, and "wavering" or "routing" when it is), its siege works. Over them the fight's
 * objective and how it stands, how long it has gone on, and a besieged town's food; under them a ticker of the latest
 * news. The numbers roll and the bars ease to their new values; a side that loses a lot at once flashes red. The War HUD
 * key (N) switches it between full and one slim bar; the client config turns it off. It stands in for the battle's
 * boss bars while it shows, and for the calendar chip.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID, value = Dist.CLIENT)
public final class WarHud {

    private WarHud() {}

    public static final KeyMapping TOGGLE = new KeyMapping("key.mc_assistant.war_hud", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, "key.categories.mc_assistant");
    /** [warcommand] The war bar's quick options: the bar opened to click on. */
    public static final KeyMapping BAR = new KeyMapping("key.mc_assistant.war_bar", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, "key.categories.mc_assistant");   // [belong94] B is the plot book's

    /** The bed, the ink, the faint ink. */
    static final int BED = 0xD0101418, BED_EDGE = 0xFF3A4048, INK = 0xFFF0F0F0, FAINT = 0xFFA8B0BA, GOLD = 0xFFE0B24A;
    static final int RED = 0xFFC2452F, AMBER = 0xFFD39B2A, GREEN = 0xFF4E9A3A;

    private static CompoundTag data = new CompoundTag();
    private static long heardAt, shownAt = -1, hiddenAt = -1, slimAt;
    private static boolean slim = false, slimLoaded;
    private static final ItemStack[] CREST = { ItemStack.EMPTY, ItemStack.EMPTY };
    /** The numbers as shown (easing toward the truth): per side alive, killed, wounded, taken, worth, morale. */
    private static final float[][] SHOWN = new float[2][6];
    private static final long[] FLASH = new long[2];
    private static final int[] LAST_ALIVE = { -1, -1 };
    private static long lastFrame;
    private static String tickerLine = "";
    private static long tickerAt;

    /** A state from the server: shown (or, empty, slid away). */
    public static void heard(CompoundTag t) {
        long now = System.currentTimeMillis();
        if (t == null || t.isEmpty()) {
            if (showing() && hiddenAt < 0) hiddenAt = now;
            return;
        }
        boolean fresh = !showing() || !t.getString("key").equals(data.getString("key"));
        if (fresh) {
            shownAt = now;
            for (float[] s : SHOWN) java.util.Arrays.fill(s, 0);
            LAST_ALIVE[0] = LAST_ALIVE[1] = -1;
        }
        hiddenAt = -1;
        heardAt = now;
        data = t;
        ListTag sides = t.getList("sides", Tag.TAG_COMPOUND);
        Minecraft mc = Minecraft.getInstance();
        for (int i = 0; i < 2 && i < sides.size(); i++) {
            CompoundTag s = sides.getCompound(i);
            if (mc.level != null) CREST[i] = ItemStack.parseOptional(mc.level.registryAccess(), s.getCompound("crest"));
            int alive = s.getInt("alive");
            if (LAST_ALIVE[i] >= 0 && LAST_ALIVE[i] - alive >= Math.max(2, s.getInt("mustered") / 10)) FLASH[i] = now;
            LAST_ALIVE[i] = alive;
            if (fresh) {
                SHOWN[i][0] = alive;
                SHOWN[i][4] = s.getInt("worth");
                SHOWN[i][5] = s.getInt("morale");
            }
        }
        ListTag news = t.getList("news", Tag.TAG_STRING);
        String latest = news.isEmpty() ? "" : news.getString(news.size() - 1);
        if (!latest.equals(tickerLine)) {
            tickerLine = latest;
            tickerAt = now;
        }
    }

    /** Is the HUD on the screen (or sliding)? */
    public static boolean showing() {
        if (!UiConfig.warHud()) return false;
        long now = System.currentTimeMillis();
        if (shownAt < 0) return false;
        if (now - heardAt > 3000 && hiddenAt < 0) hiddenAt = heardAt + 3000;
        return hiddenAt < 0 || now - hiddenAt < 400;
    }

    @EventBusSubscriber(modid = McAssistantMod.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Keys {
        private Keys() {}

        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
            event.register(TOGGLE);
            event.register(BAR);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!slimLoaded) {
            slimLoaded = true;
            slim = UiConfig.warHudSlim();
        }
        while (BAR.consumeClick()) {                                             // [warcommand] the war bar, to click on
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof WarBarScreen) mc.setScreen(null);
            else if (mc.screen == null && showing()) mc.setScreen(new WarBarScreen());
            else if (mc.screen == null && mc.player != null)
                mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("No battle or war near you: the war bar opens near the fighting."), true);
        }
        while (TOGGLE.consumeClick()) {
            slim = !slim;
            slimAt = System.currentTimeMillis();
            UiConfig.setWarHudSlim(slim);
        }
    }

    /** The battle's boss bars give way to the HUD while it shows. */
    @SubscribeEvent
    public static void onLayer(RenderGuiLayerEvent.Pre event) {
        if (event.getName().equals(VanillaGuiLayers.BOSS_OVERLAY) && showing()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.level == null || !showing()) return;
        if (mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) return;
        GuiGraphics g = event.getGuiGraphics();
        draw(g, mc.font, g.guiWidth(), g.guiHeight(), System.currentTimeMillis());
    }

    /** The HUD drawn on a screen of this size, at this moment. */
    static void draw(GuiGraphics g, Font font, int sw, int sh, long now) {
        float dt = lastFrame == 0 ? 0.016F : Math.min(0.25F, (now - lastFrame) / 1000F);
        lastFrame = now;
        ease(dt);
        float in = UiStyle.easeOut(Math.min(1F, (now - shownAt) / 350F));
        if (hiddenAt >= 0) in = Math.min(in, 1F - UiStyle.easeOut(Math.min(1F, (now - hiddenAt) / 350F)));
        int[] p = WarHudLayout.panel(sw, sh, slim);
        int slide = Math.round((1F - in) * (p[3] + WarHudLayout.TOP + 2));
        g.pose().pushPose();
        g.pose().translate(0, -slide, 300);
        if (slim) slim(g, font, p, now);
        else full(g, font, p, now);
        if (!(Minecraft.getInstance().screen instanceof WarBarScreen)) prompt(g, font, p, now);
        g.pose().popPose();
    }

    /** The latest state from the server (the war bar reads it). */
    static CompoundTag data() {
        return data;
    }

    static boolean slim() {
        return slim;
    }

    /**
     * [warcommand] Under the bar: an offer waiting on our answer, blinking, with its timer and the key to answer it; else, for
     * a leader, the key for the quick options, faint.
     */
    static void prompt(GuiGraphics g, Font font, int[] p, long now) {
        CompoundTag bar = data.getCompound("bar");
        String key = BAR.getTranslatedKeyMessage().getString();
        int y = p[1] + p[3] + 2;
        if (bar.contains("offer")) {
            CompoundTag o = bar.getCompound("offer");
            String line = o.getString("words") + "  [" + key + "] to answer · " + o.getInt("left") + "s";
            String shown = UiStyle.clip(font, line, p[2] - 8);
            boolean on = (now / 500) % 2 == 0;
            g.fill(p[0], y, p[0] + p[2], y + 12, on ? 0xE0503A10 : 0xE0302410);
            g.fill(p[0], y, p[0] + 2, y + 12, GOLD);
            g.drawString(font, shown, p[0] + 6, y + 2, GOLD, true);
        } else if (bar.getBoolean("leader")) {
            String hint = "[" + key + "] quick orders";
            g.drawString(font, hint, p[0] + p[2] - font.width(hint) - 2, y, 0xA0A8B0BA, true);
        }
    }

    /** The shown numbers eased toward the truth. */
    static void ease(float dt) {
        ListTag sides = data.getList("sides", Tag.TAG_COMPOUND);
        float k = Math.min(1F, dt * 6F);
        for (int i = 0; i < 2 && i < sides.size(); i++) {
            CompoundTag s = sides.getCompound(i);
            float[] want = { s.getInt("alive"), s.getInt("killed"), s.getInt("wounded"), s.getInt("taken"), s.getInt("worth"), s.getInt("morale") };
            for (int j = 0; j < 6; j++) {
                SHOWN[i][j] += (want[j] - SHOWN[i][j]) * k;
                if (Math.abs(want[j] - SHOWN[i][j]) < 0.02F) SHOWN[i][j] = want[j];
            }
        }
    }

    // ------------------------------------------------------------------ full

    static void full(GuiGraphics g, Font font, int[] p, long now) {
        int x = p[0], y = p[1], w = p[2], h = p[3];
        ListTag sides = data.getList("sides", Tag.TAG_COMPOUND);
        int ca = sides.size() > 0 ? 0xFF000000 | sides.getCompound(0).getInt("colour") : 0xFF4A82C8;
        int cb = sides.size() > 1 ? 0xFF000000 | sides.getCompound(1).getInt("colour") : 0xFFC2452F;
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BED_EDGE);
        g.fill(x, y, x + w, y + h, BED);
        // Each side's colour along the top, and a wash down its half.
        g.fill(x, y, x + w / 2, y + 2, ca);
        g.fill(x + w / 2, y, x + w, y + 2, cb);
        g.fill(x, y + 2, x + w / 2, y + h, UiStyle.alpha(ca, 0.10F));
        g.fill(x + w / 2, y + 2, x + w, y + h, UiStyle.alpha(cb, 0.10F));
        g.fill(x + w / 2, y + 4, x + w / 2 + 1, y + h - WarHudLayout.TICKER - 2, 0x40FFFFFF);
        // The header: the objective, the time, the food.
        int hy = y + WarHudLayout.PAD;
        String obj = data.getString("objective");
        String time = clock(data.getLong("elapsed"));
        int tw = font.width(time);
        String food = data.getBoolean("siege") ? "Food " + String.format(java.util.Locale.ROOT, "%.1f", data.getDouble("food")) + "d" : "";
        int fw = food.isEmpty() ? 0 : font.width(food);
        int room = w - 2 * WarHudLayout.PAD - tw - fw - 12;
        String o = UiStyle.clip(font, obj, room);
        g.drawString(font, o, x + (w - font.width(o)) / 2, hy, GOLD, true);
        g.drawString(font, time, x + w - WarHudLayout.PAD - tw, hy, FAINT, false);
        if (!food.isEmpty()) {
            double d = data.getDouble("food");
            g.drawString(font, food, x + WarHudLayout.PAD, hy, d < 1.5 ? RED : d < 3 ? AMBER : FAINT, false);
        }
        for (int i = 0; i < 2 && i < sides.size(); i++) side(g, font, WarHudLayout.column(p, i), sides.getCompound(i), i, now);
        ticker(g, font, WarHudLayout.ticker(p), now);
    }

    /** One side's column; side 1 mirrored (its edge on the right). */
    static void side(GuiGraphics g, Font font, int[] c, CompoundTag s, int i, long now) {
        int x = c[0], y = c[1], w = c[2], row = WarHudLayout.ROW;
        boolean right = i == 1;
        int colour = 0xFF000000 | s.getInt("colour");
        // Red flash on heavy losses.
        float fl = 1F - Math.min(1F, (now - FLASH[i]) / 700F);
        if (fl > 0) g.fill(x - 2, y - 2, x + w + 2, y + c[3] + 1, UiStyle.alpha(RED, 0.35F * fl));
        // Crest and name; town and worth.
        int cx = right ? x + w - 16 : x;
        if (!CREST[i].isEmpty()) g.renderItem(CREST[i], cx, y);
        String name = s.getString("name");
        int tx = right ? x : x + 19, tw = w - 19;
        text(g, font, UiStyle.clip(font, name, tw), tx, y, tw, right, INK, true);
        String worth = "≈" + UiStyle.number(Math.round(SHOWN[i][4])) + "c";
        String works = s.getInt("engines") > 0 ? s.getString("works") : "";
        String l2 = works.isEmpty() ? worth : worth + " · " + works;
        text(g, font, UiStyle.clip(font, l2, tw), tx, y + row, tw, right, FAINT, false);
        // The commander: face, name, character.
        int fy = y + 2 * row + 1;
        int fx = right ? x + w - WarHudLayout.FACE : x;
        LivingEntity e = s.getInt("captainId") < 0 ? null : FolkPortrait.find(s.getInt("captainId"), s.hasUUID("captainUuid") ? s.getUUID("captainUuid") : null);
        if (e != null) FolkPortrait.draw(g, font, e, s.getString("captain"), s.getInt("colour"), 0, fx, fy, WarHudLayout.FACE, WarHudLayout.FACE, true, -1, -1);
        else {
            g.fill(fx, fy, fx + WarHudLayout.FACE, fy + WarHudLayout.FACE, UiStyle.alpha(colour, 0.6F));
            String ini = s.getString("captain").isEmpty() ? "?" : s.getString("captain").replace("Captain ", "").substring(0, 1);
            g.drawString(font, ini, fx + (WarHudLayout.FACE - font.width(ini)) / 2, fy + 6, INK, true);
        }
        int ctx = right ? x : x + WarHudLayout.FACE + 3, ctw = w - WarHudLayout.FACE - 3;
        text(g, font, UiStyle.clip(font, s.getString("captain").isEmpty() ? "No commander" : s.getString("captain"), ctw), ctx, fy, ctw, right, INK, false);
        String style = s.getString("style");
        // [warcommand] Its standing order and its shape, if a commander gave one; unpaid or hungry, said so.
        String ord = s.getString("orders"), form = s.getString("formation");
        String under = !ord.isEmpty() ? ord + (form.isEmpty() ? "" : " · " + form) : style.isEmpty() ? form : style.split(":")[0];
        if (s.getInt("unpaid") > 0) under = "UNPAID · " + under;
        else if (s.getInt("hungry") > 0) under = "HUNGRY · " + under;
        text(g, font, UiStyle.clip(font, under, ctw), ctx, fy + row - 1, ctw, right, s.getInt("unpaid") + s.getInt("hungry") > 0 ? AMBER : FAINT, false);
        // The troops bar: standing out of mustered, draining.
        int by = y + 4 * row + 2, mustered = Math.max(1, s.getInt("mustered"));
        float frac = Math.max(0, Math.min(1, SHOWN[i][0] / mustered));
        g.fill(x, by, x + w, by + 7, 0xFF2A2F36);
        int fillW = Math.round((w - 2) * frac);
        int bx0 = right ? x + w - 1 - fillW : x + 1;
        g.fill(bx0, by + 1, bx0 + fillW, by + 6, colour);
        g.fill(bx0, by + 1, bx0 + fillW, by + 2, 0x40FFFFFF);
        String men = Math.round(SHOWN[i][0]) + " / " + mustered;
        g.pose().pushPose();
        g.pose().translate(0, 0, 10);
        g.drawString(font, men, x + (w - font.width(men)) / 2, by, INK, true);
        g.pose().popPose();
        // Killed, wounded, taken; morale.
        int ky = y + 5 * row + 2;
        int mw = Math.min(70, w / 3);
        String kwt = Math.round(SHOWN[i][1]) + " killed · " + Math.round(SHOWN[i][2]) + " wounded · " + Math.round(SHOWN[i][3]) + " taken";
        if (font.width(kwt) > w - mw - 4) kwt = Math.round(SHOWN[i][1]) + " dead · " + Math.round(SHOWN[i][2]) + " hurt · " + Math.round(SHOWN[i][3]) + " held";
        String sp = s.getString("spirit");
        int kx = right ? x + mw + 4 : x;
        UiStyle.text(g, font, UiStyle.clip(font, kwt, w - mw - 4), kx, ky, w - mw - 4, FAINT);
        int mx = right ? x : x + w - mw;
        float m = SHOWN[i][5] / 100F;
        int mc = sp.equals("ROUTING") ? RED : sp.equals("WAVERING") ? AMBER : m > 0.55F ? GREEN : AMBER;
        if (sp.equals("ROUTING") && (now / 300) % 2 == 0) mc = 0xFFFF6A50;
        g.fill(mx, ky + 1, mx + mw, ky + 7, 0xFF2A2F36);
        g.fill(mx + 1, ky + 2, mx + 1 + Math.round((mw - 2) * m), ky + 6, mc);
        if (!sp.equals("STEADY")) {
            String word = sp.equals("ROUTING") ? "ROUTING" : "wavering";
            g.pose().pushPose();
            g.pose().translate(0, 0, 10);
            g.drawString(font, word, mx + (mw - font.width(word)) / 2, ky, INK, true);
            g.pose().popPose();
        }
    }

    static void text(GuiGraphics g, Font font, String s, int x, int y, int w, boolean right, int ink, boolean shadow) {
        int at = right ? x + w - font.width(s) : x;
        g.drawString(font, s, at, y, ink, shadow);
    }

    /** The ticker: the latest news sliding in. */
    static void ticker(GuiGraphics g, Font font, int[] t, long now) {
        g.fill(t[0], t[1], t[0] + t[2], t[1] + 1, 0x30FFFFFF);
        if (tickerLine.isEmpty()) return;
        float in = UiStyle.easeOut(Math.min(1F, (now - tickerAt) / 450F));
        String s = "» " + UiStyle.clip(font, tickerLine, t[2] - 12);
        int x = t[0] + Math.round((1F - in) * 40);
        g.drawString(font, s, x, t[1] + 2, UiStyle.alpha(INK, Math.max(0.15F, in)), false);
    }

    static String clock(long ticks) {
        long s = ticks / 20, m = s / 60;
        return m >= 60 ? (m / 60) + "h " + (m % 60) + "m" : m + "m " + String.format(java.util.Locale.ROOT, "%02d", s % 60) + "s";
    }

    // ------------------------------------------------------------------ slim

    static void slim(GuiGraphics g, Font font, int[] p, long now) {
        int x = p[0], y = p[1], w = p[2], h = p[3];
        ListTag sides = data.getList("sides", Tag.TAG_COMPOUND);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BED_EDGE);
        g.fill(x, y, x + w, y + h, BED);
        int quarter = w / 4;
        for (int i = 0; i < 2 && i < sides.size(); i++) {
            CompoundTag s = sides.getCompound(i);
            int colour = 0xFF000000 | s.getInt("colour");
            boolean right = i == 1;
            int bx = right ? x + w - quarter - 2 : x + 2;
            float frac = Math.max(0, Math.min(1, SHOWN[i][0] / Math.max(1, s.getInt("mustered"))));
            g.fill(bx, y + 3, bx + quarter, y + h - 3, 0xFF2A2F36);
            int fw = Math.round((quarter - 2) * frac);
            int fx = right ? bx + quarter - 1 - fw : bx + 1;
            g.fill(fx, y + 4, fx + fw, y + h - 4, colour);
            float fl = 1F - Math.min(1F, (now - FLASH[i]) / 700F);
            if (fl > 0) g.fill(bx, y + 1, bx + quarter, y + h - 1, UiStyle.alpha(RED, 0.4F * fl));
            String n = Math.round(SHOWN[i][0]) + (s.getString("spirit").equals("ROUTING") ? " ROUT" : s.getString("spirit").equals("WAVERING") ? " ~" : "");
            g.drawString(font, n, bx + (quarter - font.width(n)) / 2, y + 3, INK, true);
        }
        String o = UiStyle.clip(font, data.getString("objective"), w - 2 * quarter - 12);
        g.drawString(font, o, x + (w - font.width(o)) / 2, y + 3, GOLD, true);
    }

    /** Tests and pictures: the state now. */
    public static CompoundTag stateForPictures() {
        return data;
    }
}
