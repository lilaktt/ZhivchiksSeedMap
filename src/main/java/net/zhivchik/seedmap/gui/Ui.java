package net.zhivchik.seedmap.gui;

import net.zhivchik.seedmap.L;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#if MC >= 1.21.6
import net.minecraft.client.renderer.RenderPipelines;
//#elseif MC >= 1.21.4
import net.minecraft.client.renderer.RenderType;
//#endif
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

public final class Ui {
    public static final int BG = 0xFF0F141B;
    public static final int BG_SOFT = 0xC0161B22;
    public static final int BG_ROW_HOVER = 0x40FFFFFF;
    public static final int BORDER = 0xFF2B3542;
    public static final int ACCENT = 0xFF4FD1FF;
    public static final int ACCENT_DIM = 0x804FD1FF;
    public static final int TEXT = 0xFFE6EDF3;
    public static final int MUTED = 0xFF8B98A5;
    public static final int GOOD = 0xFF57E389;
    public static final int WARN = 0xFFFFC857;
    public static final int BAD = 0xFFFF6B6B;

    private Ui() {}

    public static void panel(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int bg, int border) {
        g.fill(x0 + 1, y0, x1 - 1, y0 + 1, border);
        g.fill(x0 + 1, y1 - 1, x1 - 1, y1, border);
        g.fill(x0, y0 + 1, x0 + 1, y1 - 1, border);
        g.fill(x1 - 1, y0 + 1, x1, y1 - 1, border);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, bg);
    }

    public static void panel(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
        panel(g, x0, y0, x1, y1, BG, BORDER);
    }

    public static void sectionTitle(GuiGraphicsExtractor g, Font font, String text, int x, int y, int width) {
        g.text(font, text, x, y, ACCENT, false);
        int w = font.width(text);
        g.fill(x + w + 4, y + 4, x + width, y + 5, BORDER);
    }

    public static void arrow(GuiGraphicsExtractor g, float cx, float cy, float angleDeg, int size, int color, int outline) {
        push(g);
        translate(g, cx, cy);
        rotate(g, (float) Math.toRadians(angleDeg));
        triangle(g, size + 1, outline);
        triangle(g, size, color);
        pop(g);
    }

    private static void triangle(GuiGraphicsExtractor g, int size, int color) {
        int h = size * 2;
        for (int i = 0; i < h; i++) {
            int half = Math.max(0, (i * size) / h);
            int y = -size + i;

            if (i > h * 3 / 4) {
                int notch = (i - h * 3 / 4) * size / (h / 4 + 1);
                g.fill(-half, y, -notch / 2, y + 1, color);
                g.fill(notch / 2, y, half + 1, y + 1, color);
                continue;
            }
            g.fill(-half, y, half + 1, y + 1, color);
        }
    }

    public static void dot(GuiGraphicsExtractor g, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int dx = (int) Math.floor(Math.sqrt(r * r - dy * dy + 0.5));
            g.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
        }
    }

    public static void push(GuiGraphicsExtractor g) {
//#if MC >= 1.21.6
        g.pose().pushMatrix();
//#else
        g.pose().pushPose();
//#endif
    }

    public static void pop(GuiGraphicsExtractor g) {
//#if MC >= 1.21.6
        g.pose().popMatrix();
//#else
        g.pose().popPose();
//#endif
    }

    public static void translate(GuiGraphicsExtractor g, float x, float y) {
//#if MC >= 1.21.6
        g.pose().translate(x, y);
//#else
        g.pose().translate(x, y, 0f);
//#endif
    }

    public static void scale(GuiGraphicsExtractor g, float sx, float sy) {
//#if MC >= 1.21.6
        g.pose().scale(sx, sy);
//#else
        g.pose().scale(sx, sy, 1f);
//#endif
    }

    public static void rotate(GuiGraphicsExtractor g, float radians) {
//#if MC >= 1.21.6
        g.pose().rotate(radians);
//#else
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotation(radians));
//#endif
    }

    public static void layer(GuiGraphicsExtractor g) {
//#if MC >= 1.21.6
        g.nextStratum();
//#else
        g.flush();
        g.pose().translate(0f, 0f, 120f);
//#endif
    }

    public static void tooltip(GuiGraphicsExtractor g, Font font, Component text, int x, int y) {
//#if MC >= 1.21.6
        g.setTooltipForNextFrame(font, text, x, y);
//#else
        g.renderTooltip(font, text, x, y);
//#endif
    }

    public static void tooltip(GuiGraphicsExtractor g, Font font, List<Component> lines, int x, int y) {
//#if MC >= 1.21.6
        g.setComponentTooltipForNextFrame(font, lines, x, y);
//#else
        g.renderComponentTooltip(font, lines, x, y);
//#endif
    }

    public static void wrapped(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int width, int color) {
//#if MC >= 1.21.4
        g.textWithWordWrap(font, text, x, y, width, color, false);
//#else
        g.textWithWordWrap(font, text, x, y, width, color);
//#endif
    }

    public static void image(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h, int texW, int texH) {
//#if MC >= 1.21.6
        g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, w, h, texW, texH, texW, texH);
//#elseif MC >= 1.21.4
        g.blit(RenderType::guiTextured, id, x, y, 0f, 0f, w, h, texW, texH, texW, texH);
//#else
        g.blit(id, x, y, w, h, 0f, 0f, texW, texH, texW, texH);
//#endif
    }

    public static void tinted(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h, int texSize, int argb) {
//#if MC >= 1.21.6
        g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, w, h, texSize, texSize, texSize, texSize, argb);
//#elseif MC >= 1.21.4
        g.blit(RenderType::guiTextured, id, x, y, 0f, 0f, w, h, texSize, texSize, texSize, texSize, argb);
//#else
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(((argb >> 16) & 0xFF) / 255f, ((argb >> 8) & 0xFF) / 255f,
                (argb & 0xFF) / 255f, ((argb >>> 24) & 0xFF) / 255f);
        g.blit(id, x, y, w, h, 0f, 0f, texSize, texSize, texSize, texSize);
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
//#endif
    }

    public static void region(GuiGraphicsExtractor g, Identifier id, int x, int y, int w, int h, float u0, float u1, float v0, float v1, int texSize) {
        int uw = Math.round((u1 - u0) * texSize), vh = Math.round((v1 - v0) * texSize);
//#if MC >= 1.21.6
        g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, u0 * texSize, v0 * texSize, w, h, uw, vh, texSize, texSize);
//#elseif MC >= 1.21.4
        g.blit(RenderType::guiTextured, id, x, y, u0 * texSize, v0 * texSize, w, h, uw, vh, texSize, texSize);
//#else
        g.blit(id, x, y, w, h, u0 * texSize, v0 * texSize, uw, vh, texSize, texSize);
//#endif
    }

    public static DynamicTexture newTexture(String label, int w, int h) {
//#if MC >= 1.21.6
        return new DynamicTexture(() -> label, w, h, false);
//#else
        return new DynamicTexture(w, h, false);
//#endif
    }

    public static DynamicTexture wrapTexture(String label, NativeImage img) {
//#if MC >= 1.21.6
        return new DynamicTexture(() -> label, img);
//#else
        return new DynamicTexture(img);
//#endif
    }

    public static void setPixel(NativeImage img, int x, int y, int argb) {
//#if MC >= 1.21.4
        img.setPixel(x, y, argb);
//#else
        img.setPixelRGBA(x, y, (argb & 0xFF00FF00) | ((argb & 0xFF) << 16) | ((argb >> 16) & 0xFF));
//#endif
    }

    public static Identifier registerTexture(String name, DynamicTexture tex) {
        Identifier id = Identifier.fromNamespaceAndPath("zhivchiks_seedmap", "dynamic/" + name);
        Minecraft.getInstance().getTextureManager().register(id, tex);
        return id;
    }

    public static void releaseTexture(Identifier id) {
        if (id != null) Minecraft.getInstance().getTextureManager().release(id);
    }

    public static int withAlpha(int argb, int alpha) {
        return (alpha << 24) | (argb & 0xFFFFFF);
    }

    public static String formatDistance(double blocks) {
        if (blocks >= 10000) return L.t("zsm.unit.km", String.format("%.1f", blocks / 1000.0));
        return L.t("zsm.unit.m", Math.round(blocks));
    }

    public static String trim(Font font, String s, int width) {
        if (font.width(s) <= width) return s;
        String ell = "…";
        int w = width - font.width(ell);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (font.width(b.toString() + s.charAt(i)) > w) break;
            b.append(s.charAt(i));
        }
        return b + ell;
    }
}
