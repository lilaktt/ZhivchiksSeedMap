package net.zhivchik.seedmap.gui;

import net.zhivchik.seedmap.L;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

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
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().rotate((float) Math.toRadians(angleDeg));
        triangle(g, size + 1, outline);
        triangle(g, size, color);
        g.pose().popMatrix();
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
