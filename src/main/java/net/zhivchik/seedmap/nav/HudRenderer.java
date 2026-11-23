package net.zhivchik.seedmap.nav;

import net.zhivchik.seedmap.Mc;

import net.zhivchik.seedmap.L;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.catalog.StructureCategory;
import net.zhivchik.seedmap.engine.SeedWorld;
import net.zhivchik.seedmap.engine.StructureHit;
import net.zhivchik.seedmap.engine.WorldManager;
import net.zhivchik.seedmap.gui.Ui;

public final class HudRenderer {
    private static final ItemStack MARKER = new ItemStack(Items.FILLED_MAP);
    public static final int HEIGHT = 30;

    private static Navigator.Target preview() {
        return new Navigator.Target("", Level.OVERWORLD, 1347, 64, -377, StructureCategory.VILLAGE,
                StructureCategory.VILLAGE.name() + " (" + L.opt("zsm.variant.village_plains") + ")", null);
    }

    private HudRenderer() {}

    public static void render(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (ZhivchikSeedMap.config == null || !ZhivchikSeedMap.config.hudEnabled) return;
        if (Mc.hudHidden() || mc.player == null || mc.level == null || Mc.screen() != null && !(Mc.screen() instanceof ChatScreen)) return;
        Navigator.Target t = Navigator.target();
        boolean searching = Navigator.isSearching();
        int w = t == null && !searching ? 150 : width(mc.font, t, searching);
        int[] pos = clampedPos(mc, w);
        int h = 0;
        if (t != null || searching) {
            draw(g, pos[0], pos[1], t, searching);
            h = t == null ? 22 : HEIGHT;
        }
        LootAlerts.renderNearby(g, mc, pos[0], pos[1] + h + (h > 0 ? 2 : 0), w);
        LootAlerts.renderBanner(g, mc);
    }

    public static int drawPreview(GuiGraphicsExtractor g, int x, int y) {
        Navigator.Target t = Navigator.target();
        if (t == null) t = preview();
        draw(g, x, y, t, false);
        return width(Minecraft.getInstance().font, t, false);
    }

    public static int previewWidth() {
        Navigator.Target t = Navigator.target();
        return width(Minecraft.getInstance().font, t == null ? preview() : t, false);
    }

    public static int[] clampedPos(Minecraft mc, int w) {
        int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
        int x = ZhivchikSeedMap.config.hudX < 0 ? (sw - w) / 2 : Math.max(0, Math.min(sw - w, ZhivchikSeedMap.config.hudX));
        int y = Math.max(0, Math.min(sh - HEIGHT, ZhivchikSeedMap.config.hudY));
        return new int[]{x, y};
    }

    private static String title(Navigator.Target t, boolean searching) {
        if (t == null) return L.t("zsm.hudrenderer.1", Navigator.searchLabel(), dots());
        return t.title();
    }

    private static String line2(Navigator.Target t, boolean searching) {
        Minecraft mc = Minecraft.getInstance();
        if (searching) return L.t("zsm.hudrenderer.2", dots());
        boolean sameDim = mc.level == null || mc.level.dimension().equals(t.dim()) || t.worldKey().isEmpty();
        if (!sameDim) return L.t("zsm.hudrenderer.3", dimName(t.dim().identifier().getPath()));
        double dist = mc.player != null && !t.worldKey().isEmpty() ? t.distTo(mc.player.getX(), mc.player.getZ()) : 1232;
        String s = Ui.formatDistance(dist) + "  ·  X " + t.x() + "  Z " + t.z();
        StructureHit h = t.hit();
        if (h != null && h.y < 40 && (h.category == StructureCategory.ANCIENT_CITY || h.category == StructureCategory.TRIAL_CHAMBERS
                || h.category == StructureCategory.STRONGHOLD)) {
            s += "  Y " + h.y;
        }
        return s;
    }

    private static int width(Font font, Navigator.Target t, boolean searching) {
        if (t == null) return font.width(title(null, true)) + 30;
        LootAlerts.Status st = targetStatus(t);
        int chip = st != null && st != LootAlerts.Status.UNCHECKED ? font.width(st.label()) + 14 : 0;
        return Math.max(font.width(title(t, searching)) + chip, font.width(line2(t, searching))) + 52;
    }

    private static LootAlerts.Status targetStatus(Navigator.Target t) {
        if (t == null || t.hit() == null || t.worldKey().isEmpty()) return null;
        SeedWorld w = WorldManager.get();
        if (w == null || !w.key.equals(t.worldKey())) return null;
        return LootAlerts.status(w, t.dim(), t.hit());
    }

    private static void draw(GuiGraphicsExtractor g, int x, int y, Navigator.Target t, boolean searching) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        if (t == null) {
            String s = title(null, true);
            int w = font.width(s) + 30;
            Ui.panel(g, x, y, x + w, y + 22);
            g.item(MARKER, x + 4, y + 3);
            g.text(font, s, x + 24, y + 7, Ui.WARN, false);
            return;
        }
        boolean preview = t.worldKey().isEmpty();
        boolean sameDim = preview || mc.level != null && mc.level.dimension().equals(t.dim());
        String title = title(t, searching), line2 = line2(t, searching);
        int w = width(font, t, searching);
        int accent = t.category() != null ? t.category().color : Ui.ACCENT;
        Ui.panel(g, x, y, x + w, y + HEIGHT);
        g.fill(x + 1, y + 1, x + 3, y + HEIGHT - 1, accent);
        g.item(t.category() != null ? t.category().iconStack() : MARKER, x + 7, y + 7);
        g.text(font, title, x + 28, y + 5, Ui.TEXT, false);
        g.text(font, line2, x + 28, y + 17, searching ? Ui.WARN : (sameDim ? Ui.MUTED : Ui.BAD), false);

        LootAlerts.Status st = targetStatus(t);
        if (st != null && st != LootAlerts.Status.UNCHECKED) {
            int cw = font.width(st.label()) + 8;
            int cx = x + 28 + font.width(title) + 6;
            Ui.panel(g, cx, y + 3, cx + cw, y + 14, Ui.withAlpha(st.color & 0xFFFFFF, 0x50), Ui.withAlpha(st.color & 0xFFFFFF, 0xD0));
            g.text(font, st.label(), cx + 4, y + 5, st.color, false);
        }
        if (ZhivchikSeedMap.config.autoNext) {
            g.text(font, "↻", x + w - 32, y + 5, Ui.GOOD, false);
        }
        if (sameDim && mc.player != null) {
            double rel;
            int col = Ui.ACCENT;
            if (preview) {
                rel = 35;
            } else {
                double dx = t.x() + 0.5 - mc.player.getX(), dz = t.z() + 0.5 - mc.player.getZ();
                double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
                rel = targetYaw - mc.player.getYRot();
                rel = ((rel % 360) + 540) % 360 - 180;
                if (t.distTo(mc.player.getX(), mc.player.getZ()) <= ZhivchikSeedMap.config.arrivalRadius) col = Ui.GOOD;
            }
            Ui.arrow(g, x + w - 12, y + HEIGHT / 2f, (float) rel, 6, col, 0xFF000000);
        }
    }

    private static String dots() {
        int n = (int) (System.currentTimeMillis() / 400 % 4);
        return ".".repeat(n);
    }

    public static String dimName(String path) {
        return switch (path) {
            case "overworld" -> L.t("zsm.hudrenderer.4");
            case "the_nether" -> L.t("zsm.seedmapscreen.4");
            case "the_end" -> L.t("zsm.seedmapscreen.5");
            default -> path;
        };
    }
}
