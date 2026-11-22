package net.zhivchik.seedmap.gui;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

public final class MarkerSprite {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("zhivchiks_seedmap", "dynamic/marker_circle");
    private static final int SIZE = 32;
    private static boolean registered;

    private MarkerSprite() {}

    private static void ensure() {
        if (registered) return;
        NativeImage img = new NativeImage(SIZE, SIZE, true);
        double c = (SIZE - 1) / 2.0, r = SIZE / 2.0 - 0.5;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                double d = Math.hypot(x - c, y - c);
                double a = Math.max(0, Math.min(1, r - d + 0.5));
                img.setPixel(x, y, ((int) Math.round(a * 255) << 24) | 0xFFFFFF);
            }
        }
        Minecraft.getInstance().getTextureManager().register(ID, new DynamicTexture(() -> "zhivchik_seedmap_marker", img));
        registered = true;
    }

    public static void circle(GuiGraphicsExtractor g, float cx, float cy, float radius, int argb) {
        ensure();

        int d = Math.max(2, Math.round(radius * 2f));
        int x = Math.round(cx - d / 2f), y = Math.round(cy - d / 2f);
        g.blit(RenderPipelines.GUI_TEXTURED, ID, x, y, 0f, 0f, d, d, SIZE, SIZE, SIZE, SIZE, argb);
    }
}
