package net.zhivchik.seedmap.gui;

import net.zhivchik.seedmap.L;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.List;

public class SyncGuideScreen extends Screen {
    private static final String CONSOLE = "https://console.firebase.google.com/";
    private static final int IMG_W = 768, IMG_H = 432;
    private static final int STEPS = 8;

    private static int page;

    private final Screen parent;
    private Button prev, next;
    private int panelX, panelW, imgX, imgY, imgW, imgH, textY;
    private List<FormattedCharSequence> body = List.of();

    public SyncGuideScreen(Screen parent) {
        super(Component.literal(L.t("zsm.syncguidescreen.17")));
        this.parent = parent;
    }

    private static Identifier image(int i) {
        return Identifier.fromNamespaceAndPath("zhivchiks_seedmap", "textures/gui/guide/step" + (i + 1) + ".png");
    }

    @Override
    protected void init() {
        page = Math.max(0, Math.min(STEPS - 1, page));
        panelW = Math.min(440, this.width - 16);
        panelX = (this.width - panelW) / 2;
        int textW = panelW - 20;
        body = this.font.split(Component.literal(L.t("zsm.syncguidescreen." + (page * 2 + 2))), textW);
        int textH = 14 + Math.min(body.size(), 6) * 10;
        int avail = this.height - 26 - textH - 36 - 8;
        imgW = Math.max(80, Math.min(panelW - 12, avail * IMG_W / IMG_H));
        imgH = imgW * IMG_H / IMG_W;
        imgX = (this.width - imgW) / 2;
        imgY = 26;
        textY = imgY + imgH + 6;

        int by = this.height - 28;
        int bw = (panelW - 24) / 4;
        prev = Button.builder(Component.literal(L.t("zsm.guide.prev")), b -> turn(-1)).bounds(panelX + 6, by, bw, 20).build();
        prev.active = page > 0;
        addRenderableWidget(prev);
        addRenderableWidget(Button.builder(Component.literal("§e" + L.t("zsm.syncguidescreen.18")), ConfirmLinkScreen.confirmLink(this, CONSOLE))
                .bounds(panelX + 10 + bw, by, bw, 20).build());
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.syncguidescreen.19")), b -> onClose())
                .bounds(panelX + 14 + bw * 2, by, bw, 20).build());
        boolean last = page == STEPS - 1;
        next = Button.builder(Component.literal(last ? "§a" + L.t("zsm.hudeditscreen.3") : L.t("zsm.guide.next")), b -> {
            if (page == STEPS - 1) onClose();
            else turn(1);
        }).bounds(panelX + 18 + bw * 3, by, bw, 20).build();
        addRenderableWidget(next);
    }

    private void turn(int d) {
        page = Math.max(0, Math.min(STEPS - 1, page + d));
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_RIGHT) {
            turn(1);
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_LEFT) {
            turn(-1);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (scrollY != 0) turn(scrollY < 0 ? 1 : -1);
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        g.fill(0, 0, this.width, this.height, 0xFF0A0D12);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        int cx = this.width / 2;
        g.centeredText(this.font, "§l" + L.t("zsm.syncguidescreen.17"), cx, 6, Ui.ACCENT);
        String counter = L.t("zsm.guide.step", page + 1, STEPS);
        g.text(this.font, counter, panelX + panelW - 6 - this.font.width(counter), 6, Ui.MUTED, false);
        int dotsW = STEPS * 8;
        for (int i = 0; i < STEPS; i++) {
            int dx = cx - dotsW / 2 + i * 8;
            g.fill(dx, 17, dx + 5, 20, i == page ? Ui.ACCENT : 0xFF2B3542);
        }
        Ui.panel(g, panelX, imgY - 4, panelX + panelW, this.height - 34);
        g.fill(imgX - 1, imgY - 1, imgX + imgW + 1, imgY + imgH + 1, Ui.BORDER);
        g.blit(RenderPipelines.GUI_TEXTURED, image(page), imgX, imgY, 0f, 0f, imgW, imgH, IMG_W, IMG_H, IMG_W, IMG_H);
        int x = panelX + 10;
        g.text(this.font, (page + 1) + ". " + L.t("zsm.syncguidescreen." + (page * 2 + 1)), x, textY, Ui.ACCENT, false);
        int y = textY + 13;
        for (int i = 0; i < body.size() && y + 9 <= this.height - 36; i++, y += 10) {
            g.text(this.font, body.get(i), x, y, Ui.TEXT, false);
        }
        super.extractRenderState(g, mouseX, mouseY, a);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
