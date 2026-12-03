package com.jrpetty.mcassistant.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/** [policylab] The Policy Lab (entity/TreasuryPage): drawn in full in the next pass. */
public class TreasuryScreen extends Screen {

    private CompoundTag data;

    public TreasuryScreen(CompoundTag data) {
        super(Component.literal("Treasury"));
        this.data = data;
    }

    public static void show(CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.screen instanceof TreasuryScreen open) { open.data = data; return; }
        mc.setScreen(new TreasuryScreen(data));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.drawString(font, data.getString("town"), 10, 10, 0xFFFFFFFF);
    }
}
