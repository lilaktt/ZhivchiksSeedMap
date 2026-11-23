package net.zhivchik.seedmap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class Mc {
    private Mc() {}

    public static Screen screen() {
//#if MC >= 26.2
        return Minecraft.getInstance().gui.screen();
//#else
        return Minecraft.getInstance().screen;
//#endif
    }

    public static void setScreen(Screen screen) {
//#if MC >= 26.2
        Minecraft.getInstance().gui.setScreen(screen);
//#else
        Minecraft.getInstance().setScreen(screen);
//#endif
    }

    public static boolean hudHidden() {
//#if MC >= 26.2
        return Minecraft.getInstance().gui.hud.isHidden();
//#else
        return Minecraft.getInstance().options.hideGui;
//#endif
    }

    public static PlayerTabOverlay tabList() {
//#if MC >= 26.2
        return Minecraft.getInstance().gui.hud.getTabList();
//#else
        return Minecraft.getInstance().gui.getTabList();
//#endif
    }

    public static void chat(Component text) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
//#if MC >= 26.1
        player.sendSystemMessage(text);
//#else
        player.displayClientMessage(text, false);
//#endif
    }

    public static void overlay(Component text) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
//#if MC >= 26.1
        player.sendOverlayMessage(text);
//#else
        player.displayClientMessage(text, true);
//#endif
    }
}
