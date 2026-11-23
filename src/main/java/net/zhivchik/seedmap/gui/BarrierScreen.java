package net.zhivchik.seedmap.gui;

import net.zhivchik.seedmap.Mc;

import net.zhivchik.seedmap.L;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.zhivchik.seedmap.SeedMapConfig;
import net.zhivchik.seedmap.engine.SeedWorld;
import net.zhivchik.seedmap.nav.Barriers;
import net.zhivchik.seedmap.nav.HudRenderer;

public class BarrierScreen extends CompatScreen {
    private final Screen parent;
    private final SeedWorld world;
    private final ResourceKey<Level> dim;
    private EditBox minX, minZ, maxX, maxZ;
    private boolean enabled;
    private String error = "";

    public BarrierScreen(Screen parent, SeedWorld world, ResourceKey<Level> dim) {
        super(Component.literal(L.t("zsm.barrierscreen.1")));
        this.parent = parent;
        this.world = world;
        this.dim = dim;
        SeedMapConfig.Barrier b = Barriers.stored(world, dim);
        this.enabled = b == null || b.enabled;
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int y = this.height / 2 - 60;
        SeedMapConfig.Barrier b = Barriers.stored(world, dim);
        minX = field(cx - 124, y + 14, b != null ? b.minX : -10000);
        minZ = field(cx + 4, y + 14, b != null ? b.minZ : -10000);
        maxX = field(cx - 124, y + 52, b != null ? b.maxX : 10000);
        maxZ = field(cx + 4, y + 52, b != null ? b.maxZ : 10000);

        int by = y + 80;
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.barrierscreen.2")), btn -> fromWorldBorder()).bounds(cx - 124, by, 120, 20).build());
        Button c1 = Button.builder(Component.literal(L.t("zsm.barrierscreen.3")), btn -> corner(true)).bounds(cx + 4, by, 58, 20).build();
        Button c2 = Button.builder(Component.literal(L.t("zsm.barrierscreen.4")), btn -> corner(false)).bounds(cx + 66, by, 58, 20).build();
        c1.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(L.t("zsm.barrierscreen.5"))));
        c2.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(L.t("zsm.barrierscreen.6"))));
        addRenderableWidget(c1);
        addRenderableWidget(c2);
        by += 24;
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.barrierscreen.7", (enabled ? "§a" + L.t("zsm.barrierscreen.8") : "§c" + L.t("zsm.barrierscreen.9")))), btn -> {
            enabled = !enabled;
            btn.setMessage(Component.literal(L.t("zsm.barrierscreen.7", (enabled ? "§a" + L.t("zsm.barrierscreen.8") : "§c" + L.t("zsm.barrierscreen.9")))));
        }).bounds(cx - 124, by, 120, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§c" + L.t("zsm.barrierscreen.10")), btn -> {
            Barriers.set(world, dim, null);
            onClose();
        }).bounds(cx + 4, by, 120, 20).build());
        by += 28;
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.barrierscreen.11")), btn -> onClose()).bounds(cx - 124, by, 120, 20).build());
        addRenderableWidget(Button.builder(Component.literal("§a" + L.t("zsm.barrierscreen.12")), btn -> save()).bounds(cx + 4, by, 120, 20).build());
    }

    private EditBox field(int x, int y, int value) {
        EditBox e = new EditBox(this.font, x, y, 120, 18, Component.empty());
        e.setMaxLength(9);
        e.setValue(Integer.toString(value));
        addRenderableWidget(e);
        return e;
    }

    private void fromWorldBorder() {
        if (this.minecraft.level == null) return;
        if (!this.minecraft.level.dimension().equals(dim)) {
            error = L.t("zsm.barrierscreen.13", HudRenderer.dimName(dim.identifier().getPath()));
            return;
        }
        WorldBorder wb = this.minecraft.level.getWorldBorder();
        minX.setValue(Integer.toString((int) Math.ceil(wb.getMinX())));
        minZ.setValue(Integer.toString((int) Math.ceil(wb.getMinZ())));
        maxX.setValue(Integer.toString((int) Math.floor(wb.getMaxX())));
        maxZ.setValue(Integer.toString((int) Math.floor(wb.getMaxZ())));
        error = "";
    }

    private void corner(boolean first) {
        if (this.minecraft.player == null) return;
        int x = (int) Math.floor(this.minecraft.player.getX()), z = (int) Math.floor(this.minecraft.player.getZ());
        (first ? minX : maxX).setValue(Integer.toString(x));
        (first ? minZ : maxZ).setValue(Integer.toString(z));
    }

    private void save() {
        try {
            int x1 = Integer.parseInt(minX.getValue()), z1 = Integer.parseInt(minZ.getValue());
            int x2 = Integer.parseInt(maxX.getValue()), z2 = Integer.parseInt(maxZ.getValue());
            if (x1 == x2 || z1 == z2) {
                error = L.t("zsm.barrierscreen.14");
                return;
            }
            SeedMapConfig.Barrier b = new SeedMapConfig.Barrier(x1, z1, x2, z2);
            b.enabled = enabled;
            Barriers.set(world, dim, b);
            onClose();
        } catch (NumberFormatException e) {
            error = L.t("zsm.barrierscreen.15");
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        g.fill(0, 0, this.width, this.height, 0xFF0A0D12);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        int cx = this.width / 2;
        int y = this.height / 2 - 60;
        Ui.panel(g, cx - 140, y - 34, cx + 140, y + 172);
        g.centeredText(this.font, L.t("zsm.barrierscreen.16", HudRenderer.dimName(dim.identifier().getPath())), cx, y - 26, Ui.ACCENT);
        g.centeredText(this.font, L.t("zsm.barrierscreen.17"), cx, y - 14, Ui.MUTED);
        g.text(this.font, L.t("zsm.barrierscreen.18"), cx - 124, y + 3, Ui.MUTED, false);
        g.text(this.font, "Z", cx + 4, y + 3, Ui.MUTED, false);
        g.text(this.font, L.t("zsm.barrierscreen.19"), cx - 124, y + 41, Ui.MUTED, false);
        g.text(this.font, "Z", cx + 4, y + 41, Ui.MUTED, false);
        if (!error.isEmpty()) g.centeredText(this.font, error, cx, y + 158, Ui.BAD);
        super.extractRenderState(g, mouseX, mouseY, a);
    }

    @Override
    public void onClose() {
        Mc.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
