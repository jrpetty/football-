package com.jrpetty.mcassistant.client;

import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

/** [wpd] The client's end of word and road: a page from the server opens (or refreshes) its screen. */
public final class PressClient {

    private PressClient() {}

    public static void page(CompoundTag page) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        switch (page.getString("kind")) {
            case "paper" -> mc.setScreen(new NewspaperScreen(page, null));
            case "press" -> {
                if (mc.screen instanceof PressDeskScreen s) s.update(page);
                else mc.setScreen(new PressDeskScreen(page));
            }
            case "coach" -> {
                if (mc.screen instanceof CoachScreen s) s.update(page);
                else mc.setScreen(new CoachScreen(page));
            }
            default -> { }
        }
    }
}
