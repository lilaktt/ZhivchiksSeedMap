package net.zhivchik.seedmap.gui;

import net.zhivchik.seedmap.Mc;

import net.zhivchik.seedmap.Keys;

import net.zhivchik.seedmap.L;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.nav.HudRenderer;

public class HudEditScreen extends CompatScreen {
    private final Screen parent;
    private boolean dragging;
    private double grabDx, grabDy;

    public HudEditScreen(Screen parent) {
        super(Component.literal(L.t("zsm.hudeditscreen.1")));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cx = this.width / 2, y = this.height - 30;
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.hudeditscreen.2")), b -> {
            ZhivchikSeedMap.config.hudX = -1;
            ZhivchikSeedMap.config.hudY = 6;
            ZhivchikSeedMap.config.save();
        }).bounds(cx - 104, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§a" + L.t("zsm.hudeditscreen.3")), b -> onClose()).bounds(cx + 4, y, 100, 20).build());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        g.fill(0, 0, this.width, this.height, 0x60000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        int w = HudRenderer.previewWidth();
        int[] p = HudRenderer.clampedPos(this.minecraft, w);
        HudRenderer.drawPreview(g, p[0], p[1]);
        boolean hover = mouseX >= p[0] && mouseX < p[0] + w && mouseY >= p[1] && mouseY < p[1] + HudRenderer.HEIGHT;
        int outline = dragging ? Ui.ACCENT : (hover ? 0xC0FFFFFF : 0x80FFFFFF);
        g.outline(p[0] - 2, p[1] - 2, w + 4, HudRenderer.HEIGHT + 4, outline);
        g.centeredText(this.font, L.t("zsm.hudeditscreen.4"), this.width / 2, this.height / 2 - 10, Ui.TEXT);
        g.centeredText(this.font, "X " + p[0] + "  Y " + p[1], this.width / 2, this.height / 2 + 4, Ui.MUTED);
        super.extractRenderState(g, mouseX, mouseY, a);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() != Keys.MOUSE_LEFT) return false;
        int w = HudRenderer.previewWidth();
        int[] p = HudRenderer.clampedPos(this.minecraft, w);
        if (event.x() >= p[0] && event.x() < p[0] + w && event.y() >= p[1] && event.y() < p[1] + HudRenderer.HEIGHT) {
            dragging = true;
            grabDx = event.x() - p[0];
            grabDy = event.y() - p[1];
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging) {
            int w = HudRenderer.previewWidth();
            int x = (int) Math.round(event.x() - grabDx), y = (int) Math.round(event.y() - grabDy);

            if (x < 6) x = 0;
            if (y < 6) y = 0;
            if (x + w > this.width - 6) x = this.width - w;
            if (y + HudRenderer.HEIGHT > this.height - 6) y = this.height - HudRenderer.HEIGHT;
            ZhivchikSeedMap.config.hudX = Math.max(0, x);
            ZhivchikSeedMap.config.hudY = Math.max(0, y);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging) {
            dragging = false;
            ZhivchikSeedMap.config.save();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public void onClose() {
        ZhivchikSeedMap.config.save();
        Mc.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
