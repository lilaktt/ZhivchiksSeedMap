package net.zhivchik.seedmap.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
//#if MC < 1.21.9
import net.zhivchik.seedmap.gui.compat.KeyEvent;
import net.zhivchik.seedmap.gui.compat.MouseButtonEvent;
//#endif

public abstract class CompatScreen extends Screen {
    protected CompatScreen(Component title) {
        super(title);
    }
//#if MC < 1.21.9

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return mouseClicked(new MouseButtonEvent(x, y, button), false);
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return super.mouseClicked(event.x(), event.y(), event.button());
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return mouseReleased(new MouseButtonEvent(x, y, button));
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        return super.mouseReleased(event.x(), event.y(), event.button());
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return mouseDragged(new MouseButtonEvent(x, y, button), dx, dy);
    }

    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return super.mouseDragged(event.x(), event.y(), event.button(), dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scancode, int modifiers) {
        return keyPressed(new KeyEvent(key, scancode, modifiers));
    }

    public boolean keyPressed(KeyEvent event) {
        return super.keyPressed(event.key(), event.scancode(), event.modifiers());
    }
//#endif
//#if MC < 1.21.6

    private boolean insideContent;

    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.renderBackground(g, mouseX, mouseY, a);
    }

    public void renderContent(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        insideContent = true;
        try {
            super.render(g, mouseX, mouseY, a);
        } finally {
            insideContent = false;
        }
    }

    @Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        extractBackground(g, mouseX, mouseY, a);
        renderContent(g, mouseX, mouseY, a);
    }

    @Override
    public void renderBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        if (!insideContent) super.renderBackground(g, mouseX, mouseY, a);
    }
//#endif
}
