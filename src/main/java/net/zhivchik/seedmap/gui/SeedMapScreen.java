package net.zhivchik.seedmap.gui;

import net.zhivchik.seedmap.L;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.catalog.StructureCategory;
import net.zhivchik.seedmap.engine.DimensionGen;
import net.zhivchik.seedmap.engine.SeedWorld;
import net.zhivchik.seedmap.engine.StructureHit;
import net.zhivchik.seedmap.engine.WorldManager;
import net.zhivchik.seedmap.engine.Workers;
import net.zhivchik.seedmap.SeedMapConfig;
import net.zhivchik.seedmap.compat.XaeroWaypoints;
import net.zhivchik.seedmap.nav.Barriers;
import net.zhivchik.seedmap.nav.IntegrityChecker;
import net.zhivchik.seedmap.nav.RealmDetector;
import net.zhivchik.seedmap.nav.SharedVisited;
import net.minecraft.client.gui.components.Tooltip;
import net.zhivchik.seedmap.map.BiomeTiles;
import net.zhivchik.seedmap.map.MapState;
import net.zhivchik.seedmap.nav.HudRenderer;
import net.zhivchik.seedmap.nav.Navigator;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SeedMapScreen extends Screen {
    private enum Tab { STRUCTURES, TARGET, WORLD }

    private static final int TOP = 24;
    private static final int SIDEBAR_W = 188;
    private static final int ROW_H = 16;
    private static final String[] PRESETS = {"normal", "large_biomes", "amplified"};

    private Tab tab;
    private int mx0, my0, mx1, my1;
    private int sx0, sy0, sx1, sy1;
    private int listY0, listY1;
    private int listScroll;
    private int arrivalRowY, biomeRowY;
    private EditBox seedField;
    private EditBox realmField;

    private boolean dragging, dragMoved;
    private double dragTotal;
    private StructureHit hovered;
    private final Map<StructureCategory, Integer> visibleCounts = new HashMap<>();
    private final List<String> zoomHints = new ArrayList<>();
    private List<StructureCategory> rowCategories = List.of();

    private String bannerText;
    private long bannerUntil;

    private int cursorBlockX = Integer.MIN_VALUE, cursorBlockZ;
    private String cursorBiome = "";

    public SeedMapScreen() {
        super(Component.literal("§b§lZhivchik's SeedMap"));
        this.tab = switch (ZhivchikSeedMap.config.sidebarTab) {
            case "target" -> Tab.TARGET;
            case "world" -> Tab.WORLD;
            default -> Tab.STRUCTURES;
        };
    }

    @Override
    protected void init() {
        this.clearWidgets();
        seedField = null;
        realmField = null;
        Minecraft mc = Minecraft.getInstance();
        MapState.syncWorld();
        if (!MapState.initialized && mc.player != null && mc.level != null) {
            MapState.centerX = mc.player.getX();
            MapState.centerZ = mc.player.getZ();
            MapState.viewDim = dimOf(mc.level.dimension());
            MapState.initialized = true;
        }

        mx0 = 4;
        my0 = TOP;
        mx1 = this.width - 4;
        my1 = this.height - 18;
        sx0 = mx0 + 4;
        sy0 = my0 + 4;
        sx1 = sx0 + SIDEBAR_W;
        sy1 = my1 - 4;

        int bx = mx1 - 24;
        addRenderableWidget(Button.builder(Component.literal("+"), b -> zoomAt(1.6, mapCx(), mapCy())).bounds(bx, my0 + 4, 20, 20).build());
        addRenderableWidget(Button.builder(Component.literal("−"), b -> zoomAt(1 / 1.6, mapCx(), mapCy())).bounds(bx, my0 + 26, 20, 20).build());
        addRenderableWidget(Button.builder(Component.literal("◎"), b -> centerOnPlayer()).bounds(bx, my0 + 48, 20, 20).build());
        addRenderableWidget(Button.builder(Component.literal(ZhivchikSeedMap.config.sidebarOpen ? "◀" : "▶"), b -> {
            ZhivchikSeedMap.config.sidebarOpen = !ZhivchikSeedMap.config.sidebarOpen;
            ZhivchikSeedMap.config.save();
            rebuildWidgets();
        }).bounds(ZhivchikSeedMap.config.sidebarOpen ? sx1 + 2 : sx0, sy0, 14, 20).build());

        if (!ZhivchikSeedMap.config.sidebarOpen) return;

        int wide = 68;
        int tw = (SIDEBAR_W - 12 - wide) / 2;
        int ty = sy0 + 4;
        addTabButton(Tab.STRUCTURES, L.t("zsm.seedmapscreen.1"), sx0 + 4, ty, wide);
        addTabButton(Tab.TARGET, L.t("zsm.seedmapscreen.2"), sx0 + 6 + wide, ty, tw);
        addTabButton(Tab.WORLD, L.t("zsm.seedmapscreen.3"), sx0 + 8 + wide + tw, ty, tw);

        int y = ty + 26;
        switch (tab) {
            case STRUCTURES -> initStructuresTab(y);
            case TARGET -> initTargetTab(y);
            case WORLD -> initWorldTab(y);
        }
    }

    private void addTabButton(Tab t, String label, int x, int y, int w) {
        Button b = Button.builder(Component.literal(tab == t ? "§b" + label : label), btn -> {
            tab = t;
            listScroll = 0;
            ZhivchikSeedMap.config.sidebarTab = switch (t) {
                case STRUCTURES -> "structures";
                case TARGET -> "target";
                case WORLD -> "world";
            };
            ZhivchikSeedMap.config.save();
            rebuildWidgets();
        }).bounds(x, y, w, 18).build();
        b.active = tab != t;
        addRenderableWidget(b);
    }

    private void initStructuresTab(int y) {
        int w3 = (SIDEBAR_W - 12) / 3;
        addDimButton(Level.OVERWORLD, L.t("zsm.seedmapscreen.3"), sx0 + 4, y, w3);
        addDimButton(Level.NETHER, L.t("zsm.seedmapscreen.4"), sx0 + 6 + w3, y, w3);
        addDimButton(Level.END, L.t("zsm.seedmapscreen.5"), sx0 + 8 + w3 * 2, y, w3);
        y += 22;
        int w2 = (SIDEBAR_W - 10) / 2;
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.seedmapscreen.6")), b -> setAllVisible(true)).bounds(sx0 + 4, y, w2, 16).build());
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.seedmapscreen.7")), b -> setAllVisible(false)).bounds(sx0 + 6 + w2, y, w2, 16).build());
        y += 18;
        addToggle(L.t("zsm.cluster.toggle"), sx0 + 4, y, SIDEBAR_W - 8, () -> ZhivchikSeedMap.config.clusterMarkers, v -> ZhivchikSeedMap.config.clusterMarkers = v);
        listY0 = y + 22;
        listY1 = sy1 - 4;
    }

    private void addDimButton(ResourceKey<Level> dim, String label, int x, int y, int w) {
        boolean sel = MapState.viewDim.equals(dim);
        Button b = Button.builder(Component.literal(sel ? "§b" + label : label), btn -> switchDim(dim)).bounds(x, y, w, 18).build();
        b.active = !sel;
        addRenderableWidget(b);
    }

    private void initTargetTab(int y) {
        int w2 = (SIDEBAR_W - 10) / 2;
        int by = sy0 + 100;
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.seedmapscreen.8")), b -> {
            Navigator.next(Minecraft.getInstance(), false);
        }).bounds(sx0 + 4, by, w2, 18).build());
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.seedmapscreen.9")), b -> {
            Navigator.clear();
            rebuildWidgets();
        }).bounds(sx0 + 6 + w2, by, w2, 18).build());
        by += 20;
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.seedmapscreen.10", onOff(ZhivchikSeedMap.config.autoNext))), b -> {
            ZhivchikSeedMap.config.autoNext = !ZhivchikSeedMap.config.autoNext;
            ZhivchikSeedMap.config.save();
            b.setMessage(Component.literal(L.t("zsm.seedmapscreen.10", onOff(ZhivchikSeedMap.config.autoNext))));
        }).bounds(sx0 + 4, by, w2, 18).build());
        arrivalRowY = by;
        addRenderableWidget(Button.builder(Component.literal("−"), b -> changeArrival(-4)).bounds(sx0 + 6 + w2, by, 14, 18).build());
        addRenderableWidget(Button.builder(Component.literal("+"), b -> changeArrival(4)).bounds(sx1 - 18, by, 14, 18).build());
        by += 20;
        int w3 = (SIDEBAR_W - 12) / 3;
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.seedmapscreen.11")), b -> {
            Navigator.Target t = Navigator.target();
            if (t != null) {
                MapState.viewDim = t.dim();
                MapState.flyTo(t.x(), t.z(), Math.max(MapState.scale, 0.5), mx1 - mx0);
                rebuildWidgets();
            }
        }).bounds(sx0 + 4, by, w3, 18).build());
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.seedmapscreen.12")), b -> {
            Navigator.Target t = Navigator.target();
            if (t != null) copy(t.x() + " " + t.y() + " " + t.z());
        }).bounds(sx0 + 6 + w3, by, w3, 18).build());
        Button looted = Button.builder(Component.literal("§c" + L.t("zsm.seedmapscreen.13")), b -> {
            if (Navigator.markTargetLooted(this.minecraft)) rebuildWidgets();
        }).bounds(sx0 + 8 + w3 * 2, by, w3, 18).build();
        looted.setTooltip(Tooltip.create(Component.literal(L.t("zsm.seedmapscreen.14"))));
        addRenderableWidget(looted);
        listY0 = by + 34;
        listY1 = sy1 - 4;
    }

    private void drawArrivalLabel(GuiGraphicsExtractor g, int mx, int my) {
        int w2 = (SIDEBAR_W - 10) / 2;
        int left = sx0 + 6 + w2 + 14, right = sx1 - 18;
        g.centeredText(this.font, L.t("zsm.seedmapscreen.15", ZhivchikSeedMap.config.arrivalRadius), (left + right) / 2, arrivalRowY + 5, Ui.TEXT);
        if (mx >= left && mx < right && my >= arrivalRowY && my < arrivalRowY + 18) {
            g.setTooltipForNextFrame(this.font, Component.literal(L.t("zsm.seedmapscreen.16")), mx, my);
        }
    }

    private void initWorldTab(int y) {
        Minecraft mc = Minecraft.getInstance();
        boolean sp = mc.hasSingleplayerServer();
        if (!sp) {
            seedField = new EditBox(this.font, sx0 + 4, y + 12, SIDEBAR_W - 48, 18, Component.literal(L.t("zsm.seedmapscreen.17")));
            seedField.setMaxLength(64);
            seedField.setValue(WorldManager.seedText(mc));
            addRenderableWidget(seedField);
            addRenderableWidget(Button.builder(Component.literal("OK"), b -> applySeed()).bounds(sx1 - 42, y + 12, 38, 18).build());
            y += 34;
            String preset = WorldManager.preset(mc);
            addRenderableWidget(Button.builder(Component.literal(L.t("zsm.seedmapscreen.18", presetName(preset))), b -> {
                String cur = WorldManager.preset(mc);
                int i = 0;
                for (int k = 0; k < PRESETS.length; k++) if (PRESETS[k].equals(cur)) i = k;
                ZhivchikSeedMap.config.serverPresets.put(WorldManager.serverId(mc), PRESETS[(i + 1) % PRESETS.length]);
                ZhivchikSeedMap.config.save();
                WorldManager.invalidate();
                Navigator.clear();
                rebuildWidgets();
            }).bounds(sx0 + 4, y, (SIDEBAR_W - 10) / 2, 18).build());

            int w2r = (SIDEBAR_W - 10) / 2;
            realmField = new EditBox(this.font, sx0 + 6 + w2r, y, w2r, 18, Component.literal(L.t("zsm.seedmapscreen.19")));
            realmField.setMaxLength(32);
            realmField.setValue(ZhivchikSeedMap.config.serverRealms.getOrDefault(WorldManager.serverId(mc), ""));
            String auto = RealmDetector.detected();
            realmField.setHint(Component.literal(auto.isEmpty() ? L.t("zsm.seedmapscreen.20") : L.t("zsm.seedmapscreen.21", auto)));
            realmField.setTooltip(Tooltip.create(Component.literal(L.t("zsm.seedmapscreen.22", (RealmDetector.source().isEmpty() ? "" : L.t("zsm.seedmapscreen.23", auto, RealmDetector.source()))))));
            realmField.setResponder(text -> {
                String v = text.trim();
                if (v.isEmpty()) ZhivchikSeedMap.config.serverRealms.remove(WorldManager.serverId(mc));
                else ZhivchikSeedMap.config.serverRealms.put(WorldManager.serverId(mc), RealmDetector.normalize(v));
                ZhivchikSeedMap.config.save();
            });
            addRenderableWidget(realmField);
            y += 22;
        } else {
            seedField = null;
            y += 12;
            addRenderableWidget(Button.builder(Component.literal(L.t("zsm.seedmapscreen.24")), b -> {
                SeedWorld w = WorldManager.get();
                if (w != null) copy(Long.toString(w.seed));
            }).bounds(sx0 + 4, y, SIDEBAR_W - 8, 18).build());
            y += 22;
        }
        y += 14;
        biomeRowY = y;
        addRenderableWidget(Button.builder(Component.literal("−"), b -> changeBiomeY(-16)).bounds(sx0 + 4, y, 18, 18).build());
        addRenderableWidget(Button.builder(Component.literal("+"), b -> changeBiomeY(16)).bounds(sx1 - 22, y, 18, 18).build());
        y += 22;
        int w2 = (SIDEBAR_W - 10) / 2;
        addToggle(L.t("zsm.seedmapscreen.25"), sx0 + 4, y, w2, () -> ZhivchikSeedMap.config.biomeBorders, v -> ZhivchikSeedMap.config.biomeBorders = v);
        addToggle(L.t("zsm.seedmapscreen.26"), sx0 + 6 + w2, y, w2, () -> ZhivchikSeedMap.config.showGrid, v -> ZhivchikSeedMap.config.showGrid = v);
        y += 20;
        addToggle("HUD", sx0 + 4, y, w2, () -> ZhivchikSeedMap.config.hudEnabled, v -> ZhivchikSeedMap.config.hudEnabled = v);
        addToggle(L.t("zsm.seedmapscreen.27"), sx0 + 6 + w2, y, w2, () -> ZhivchikSeedMap.config.sounds, v -> ZhivchikSeedMap.config.sounds = v);
        y += 20;
        addToggle(L.t("zsm.seedmapscreen.28"), sx0 + 4, y, w2, () -> ZhivchikSeedMap.config.showLabels, v -> ZhivchikSeedMap.config.showLabels = v);
        boolean hasServer = !ZhivchikSeedMap.config.syncUrl.isBlank();
        Button share = Button.builder(Component.literal(hasServer ? toggleText(L.t("zsm.seedmapscreen.29"), ZhivchikSeedMap.config.syncEnabled) : "§e" + L.t("zsm.seedmapscreen.30")),
                b -> this.minecraft.setScreen(new SyncScreen(this))).bounds(sx0 + 6 + w2, y, w2, 18).build();
        share.setTooltip(Tooltip.create(Component.literal(hasServer
                ? L.t("zsm.seedmapscreen.31")
                : L.t("zsm.seedmapscreen.32"))));
        addRenderableWidget(share);
        y += 20;
        SeedWorld w = WorldManager.get();
        Button barrier = Button.builder(Component.literal(Barriers.get(w, MapState.viewDim) != null ? L.t("zsm.seedmapscreen.33") : L.t("zsm.seedmapscreen.34")), b -> {
            SeedWorld cur = WorldManager.get();
            if (cur == null) {
                banner("§e" + L.t("zsm.seedmapscreen.35"));
                return;
            }
            this.minecraft.setScreen(new BarrierScreen(this, cur, MapState.viewDim));
        }).bounds(sx0 + 4, y, w2, 18).build();
        barrier.setTooltip(Tooltip.create(Component.literal(L.t("zsm.seedmapscreen.36"))));
        addRenderableWidget(barrier);
        addRenderableWidget(Button.builder(Component.literal(L.t("zsm.hudeditscreen.1")), b -> this.minecraft.setScreen(new HudEditScreen(this)))
                .bounds(sx0 + 6 + w2, y, w2, 18).build());
        y += 20;
        Button integrity = Button.builder(Component.literal(toggleText(L.t("zsm.seedmapscreen.37"), ZhivchikSeedMap.config.integrityCheck)), b -> {
            ZhivchikSeedMap.config.integrityCheck = !ZhivchikSeedMap.config.integrityCheck;
            ZhivchikSeedMap.config.save();
            b.setMessage(Component.literal(toggleText(L.t("zsm.seedmapscreen.37"), ZhivchikSeedMap.config.integrityCheck)));
        }).bounds(sx0 + 4, y, w2, 18).build();
        integrity.setTooltip(Tooltip.create(Component.literal(L.t("zsm.seedmapscreen.38"))));
        addRenderableWidget(integrity);
        Button xaero = Button.builder(Component.literal(XaeroWaypoints.available() ? toggleText("Xaero", ZhivchikSeedMap.config.xaeroWaypoint) : "§7Xaero —"), b -> {
            ZhivchikSeedMap.config.xaeroWaypoint = !ZhivchikSeedMap.config.xaeroWaypoint;
            ZhivchikSeedMap.config.save();
            b.setMessage(Component.literal(toggleText("Xaero", ZhivchikSeedMap.config.xaeroWaypoint)));
        }).bounds(sx0 + 6 + w2, y, w2, 18).build();
        xaero.active = XaeroWaypoints.available();
        xaero.setTooltip(Tooltip.create(Component.literal(XaeroWaypoints.available()
                ? L.t("zsm.seedmapscreen.39")
                : L.t("zsm.seedmapscreen.40"))));
        addRenderableWidget(xaero);
        y += 20;
        Button alerts = Button.builder(Component.literal(toggleText(L.t("zsm.seedmapscreen.41"), ZhivchikSeedMap.config.lootAlerts)), b -> {
            ZhivchikSeedMap.config.lootAlerts = !ZhivchikSeedMap.config.lootAlerts;
            ZhivchikSeedMap.config.save();
            b.setMessage(Component.literal(toggleText(L.t("zsm.seedmapscreen.41"), ZhivchikSeedMap.config.lootAlerts)));
        }).bounds(sx0 + 4, y, w2, 18).build();
        alerts.setTooltip(Tooltip.create(Component.literal(L.t("zsm.seedmapscreen.42"))));
        addRenderableWidget(alerts);
        Button near = Button.builder(Component.literal(toggleText(L.t("zsm.seedmapscreen.43"), ZhivchikSeedMap.config.nearbyPanel)), b -> {
            ZhivchikSeedMap.config.nearbyPanel = !ZhivchikSeedMap.config.nearbyPanel;
            ZhivchikSeedMap.config.save();
            b.setMessage(Component.literal(toggleText(L.t("zsm.seedmapscreen.43"), ZhivchikSeedMap.config.nearbyPanel)));
        }).bounds(sx0 + 6 + w2, y, w2, 18).build();
        near.setTooltip(Tooltip.create(Component.literal(L.t("zsm.seedmapscreen.44"))));
        addRenderableWidget(near);
        y += 20;
        Button clear = Button.builder(Component.literal(L.t("zsm.seedmapscreen.45", Navigator.visitedCount(w))), b -> {
            int n = Navigator.clearVisited(WorldManager.get());
            banner(L.t("zsm.seedmapscreen.46", n));
            rebuildWidgets();
        }).bounds(sx0 + 4, y, SIDEBAR_W - 8, 18).build();
        clear.setTooltip(Tooltip.create(Component.literal(L.t("zsm.seedmapscreen.47"))));
        addRenderableWidget(clear);
        listY0 = y + 24;
        listY1 = sy1 - 4;
    }

    private interface BoolGet { boolean get(); }
    private interface BoolSet { void set(boolean v); }

    private void addToggle(String label, int x, int y, int w, BoolGet get, BoolSet set) {
        addRenderableWidget(Button.builder(Component.literal(toggleText(label, get.get())), b -> {
            set.set(!get.get());
            ZhivchikSeedMap.config.save();
            b.setMessage(Component.literal(toggleText(label, get.get())));
        }).bounds(x, y, w, 18).build());
    }

    private static String toggleText(String label, boolean on) {
        return (on ? "§a✔ §f" : "§c✖ §7") + label;
    }

    private static String onOff(boolean v) {
        return v ? "§a" + L.t("zsm.barrierscreen.8") : "§c" + L.t("zsm.barrierscreen.9");
    }

    private static String presetName(String p) {
        return switch (p) {
            case "large_biomes" -> L.t("zsm.seedmapscreen.48");
            case "amplified" -> L.t("zsm.seedmapscreen.49");
            default -> L.t("zsm.seedmapscreen.50");
        };
    }

    private void applySeed() {
        if (seedField == null) return;
        Minecraft mc = Minecraft.getInstance();
        String text = seedField.getValue().trim();
        if (text.isEmpty()) {
            ZhivchikSeedMap.config.serverSeeds.remove(WorldManager.serverId(mc));
        } else {
            ZhivchikSeedMap.config.serverSeeds.put(WorldManager.serverId(mc), text);
        }
        ZhivchikSeedMap.config.save();
        WorldManager.invalidate();
        Navigator.clear();
        var parsed = WorldManager.parseSeed(text);
        banner(parsed.isPresent() ? L.t("zsm.seedmapscreen.51", parsed.getAsLong()) : "§e" + L.t("zsm.seedmapscreen.52"));
        seedField.setFocused(false);
    }

    private void changeArrival(int d) {
        ZhivchikSeedMap.config.arrivalRadius = Math.max(4, Math.min(256, ZhivchikSeedMap.config.arrivalRadius + d));
        ZhivchikSeedMap.config.save();
    }

    private void changeBiomeY(int d) {
        ZhivchikSeedMap.config.biomeY = Math.max(-64, Math.min(320, ZhivchikSeedMap.config.biomeY + d));
        ZhivchikSeedMap.config.save();
    }

    private void setAllVisible(boolean v) {
        for (StructureCategory c : rowCategories) ZhivchikSeedMap.config.setCategoryVisible(c, v);
        ZhivchikSeedMap.config.save();
    }

    private void switchDim(ResourceKey<Level> dim) {
        ResourceKey<Level> old = MapState.viewDim;
        if (old.equals(dim)) return;

        if (old.equals(Level.OVERWORLD) && dim.equals(Level.NETHER)) {
            MapState.centerX /= 8;
            MapState.centerZ /= 8;
        } else if (old.equals(Level.NETHER) && dim.equals(Level.OVERWORLD)) {
            MapState.centerX *= 8;
            MapState.centerZ *= 8;
        } else if (dim.equals(Level.END)) {
            MapState.stop();
            MapState.centerX = 0;
            MapState.centerZ = 0;
        }
        MapState.viewDim = dim;
        listScroll = 0;
        rebuildWidgets();
    }

    private static ResourceKey<Level> dimOf(ResourceKey<Level> d) {
        if (d.equals(Level.NETHER) || d.equals(Level.END)) return d;
        return Level.OVERWORLD;
    }

    private void centerOnPlayer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ResourceKey<Level> pd = dimOf(mc.level.dimension());
        if (!MapState.viewDim.equals(pd)) {
            MapState.viewDim = pd;
            rebuildWidgets();
        }
        MapState.flyTo(mc.player.getX(), mc.player.getZ(), Math.max(MapState.scale, 0.25), mx1 - mx0);
    }

    private void copy(String s) {
        Minecraft.getInstance().keyboardHandler.setClipboard(s);
        banner(L.t("zsm.seedmapscreen.53", s));
    }

    private void banner(String s) {
        bannerText = s;
        bannerUntil = System.currentTimeMillis() + 2500;
    }

    private double mapCx() {
        return (mx0 + mx1) / 2.0;
    }

    private double mapCy() {
        return (my0 + my1) / 2.0;
    }

    private double toScreenX(double bx) {
        return mapCx() + (bx - MapState.centerX) * MapState.scale;
    }

    private double toScreenY(double bz) {
        return mapCy() + (bz - MapState.centerZ) * MapState.scale;
    }

    private double toBlockX(double sx) {
        return MapState.centerX + (sx - mapCx()) / MapState.scale;
    }

    private double toBlockZ(double sy) {
        return MapState.centerZ + (sy - mapCy()) / MapState.scale;
    }

    private void zoomAt(double factor, double sx, double sy) {
        MapState.zoomSmooth(factor, sx, sy, mapCx(), mapCy());
    }

    private boolean inMap(double x, double y) {
        if (x < mx0 || x >= mx1 || y < my0 || y >= my1) return false;
        return !(ZhivchikSeedMap.config.sidebarOpen && x >= sx0 && x < sx1 && y >= sy0 && y < sy1);
    }

    private boolean inSidebar(double x, double y) {
        return ZhivchikSeedMap.config.sidebarOpen && x >= sx0 && x < sx1 && y >= sy0 && y < sy1;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        g.fill(0, 0, this.width, this.height, 0xFF0A0D12);
    }

    public int visibleMarkerCount() {
        return visible.size();
    }

    public static volatile double avgFrameMs;

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        long t0 = System.nanoTime();
        extractMap(g, mouseX, mouseY, a);
        double ms = (System.nanoTime() - t0) / 1e6;
        avgFrameMs = avgFrameMs == 0 ? ms : avgFrameMs * 0.95 + ms * 0.05;
    }

    private void extractMap(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        MapState.tick(mapCx(), mapCy());
        if (MapState.syncWorld()) {
            framesSinceCollect = 1000;
            rebuildWidgets();
        }
        Minecraft mc = Minecraft.getInstance();
        SeedWorld world = WorldManager.get();

        g.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);

        Ui.panel(g, mx0 - 1, my0 - 1, mx1 + 1, my1 + 1, 0xFF0F1419, Ui.BORDER);
        g.enableScissor(mx0, my0, mx1, my1);
        hovered = null;
        if (world != null && WorldManager.status() == WorldManager.Status.READY) {
            DimensionGen d = world.dim(MapState.viewDim);
            drawBiomes(g, world);
            if (ZhivchikSeedMap.config.showGrid) drawGrid(g);
            drawBarrier(g, world);
            collectStructures(world, d);
            drawTargetLine(g, mc);
            drawStructures(g, d, world, mouseX, mouseY);
            drawPlayer(g, mc);
            updateCursorBiome(d, mouseX, mouseY);
        } else {
            visible.clear();
            clusters.clear();
            hoveredCluster = null;
            visibleCounts.clear();
            zoomHints.clear();
            drawStatusMessage(g);
        }
        g.disableScissor();

        g.nextStratum();

        if (ZhivchikSeedMap.config.sidebarOpen) {
            Ui.panel(g, sx0, sy0, sx1, sy1);
            switch (tab) {
                case STRUCTURES -> drawStructuresTab(g, world, mouseX, mouseY);
                case TARGET -> drawTargetTab(g, world, mouseX, mouseY);
                case WORLD -> drawWorldTab(g, world);
            }
        }

        drawStatusBar(g, world, mouseX, mouseY);

        if (!zoomHints.isEmpty() && world != null) {
            int left = ZhivchikSeedMap.config.sidebarOpen ? sx1 : mx0;
            String hint = Ui.trim(this.font, L.t("zsm.seedmapscreen.54", String.join(", ", zoomHints)), mx1 - left - 40);
            int w = this.font.width(hint) + 12;
            int x = (int) mapCx() - w / 2 + (ZhivchikSeedMap.config.sidebarOpen ? SIDEBAR_W / 2 : 0);
            Ui.panel(g, x, my1 - 22, x + w, my1 - 6, Ui.BG_SOFT, Ui.BORDER);
            g.text(this.font, hint, x + 6, my1 - 18, Ui.MUTED, false);
        }

        if (bannerText != null && System.currentTimeMillis() < bannerUntil) {
            int w = this.font.width(bannerText) + 16;
            int x = this.width / 2 - w / 2;
            Ui.panel(g, x, my0 + 6, x + w, my0 + 22);
            g.text(this.font, bannerText, x + 8, my0 + 10, Ui.TEXT, false);
        }

        super.extractRenderState(g, mouseX, mouseY, a);

        if (menu != null) {
            g.nextStratum();
            drawMenu(g, mouseX, mouseY);
        } else if (hovered != null) {
            drawHoverTooltip(g, world, hovered, mouseX, mouseY);
        } else if (hoveredCluster != null) {
            drawClusterTooltip(g, hoveredCluster, mouseX, mouseY);
        }
    }

    private void drawStatusMessage(GuiGraphicsExtractor g) {
        int cx = (int) mapCx() + (ZhivchikSeedMap.config.sidebarOpen ? SIDEBAR_W / 2 : 0);
        int cy = (int) mapCy();
        String l1, l2;
        int col;
        switch (WorldManager.status()) {
            case NEED_SEED -> {
                l1 = L.t("zsm.seedmapscreen.55");
                l2 = L.t("zsm.seedmapscreen.56");
                col = Ui.WARN;
            }
            case LOADING -> {
                l1 = L.t("zsm.seedmapscreen.57", ".".repeat((int) (System.currentTimeMillis() / 350 % 4)));
                l2 = L.t("zsm.seedmapscreen.58");
                col = Ui.ACCENT;
            }
            case ERROR -> {
                l1 = L.t("zsm.seedmapscreen.59");
                l2 = String.valueOf(WorldManager.error());
                col = Ui.BAD;
            }
            default -> {
                l1 = L.t("zsm.seedmapscreen.60");
                l2 = "";
                col = Ui.MUTED;
            }
        }
        int w = Math.max(this.font.width(l1), this.font.width(l2)) + 24;
        Ui.panel(g, cx - w / 2, cy - 16, cx + w / 2, cy + 18);
        g.centeredText(this.font, l1, cx, cy - 10, col);
        g.centeredText(this.font, Ui.trim(this.font, l2, w - 12), cx, cy + 4, Ui.MUTED);
    }

    private void drawBiomes(GuiGraphicsExtractor g, SeedWorld world) {
        BiomeTiles tiles = MapState.tiles(world, MapState.viewDim);
        tiles.beginFrame();
        double scale = MapState.scale;
        double minPx = 0.8;
        int level = (int) Math.ceil(Math.log(minPx / (4.0 * scale)) / Math.log(2));
        level = Math.max(0, Math.min(BiomeTiles.MAX_LEVEL, level));
        int tileBlocks = BiomeTiles.blocksPerTile(level);
        double bx0 = toBlockX(mx0), bz0 = toBlockZ(my0), bx1 = toBlockX(mx1), bz1 = toBlockZ(my1);
        int tx0 = Math.floorDiv((int) Math.floor(bx0), tileBlocks), tx1 = Math.floorDiv((int) Math.floor(bx1), tileBlocks);
        int tz0 = Math.floorDiv((int) Math.floor(bz0), tileBlocks), tz1 = Math.floorDiv((int) Math.floor(bz1), tileBlocks);
        double cx = mapCx(), cy = mapCy();
        for (int tz = tz0; tz <= tz1; tz++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                double sx = toScreenX((double) tx * tileBlocks), sy = toScreenY((double) tz * tileBlocks);
                double size = tileBlocks * scale;
                double prio = Math.hypot(sx + size / 2 - cx, sy + size / 2 - cy);
                BiomeTiles.Tile t = tiles.request(level, tx, tz, prio);
                if (t != null) {
                    blitTile(g, t, sx, sy, size, 0f, 1f, 0f, 1f);
                    continue;
                }

                for (int up = 1; up <= 5 && level + up <= BiomeTiles.MAX_LEVEL; up++) {
                    int f = 1 << up;
                    int ptx = Math.floorDiv(tx, f), ptz = Math.floorDiv(tz, f);
                    BiomeTiles.Tile p = tiles.peekReady(level + up, ptx, ptz);
                    if (p == null) continue;
                    float u0 = (float) (tx - ptx * f) / f, v0 = (float) (tz - ptz * f) / f;
                    blitTile(g, p, sx, sy, size, u0, u0 + 1f / f, v0, v0 + 1f / f);
                    break;
                }
            }
        }
        tiles.evict();
    }

    private void blitTile(GuiGraphicsExtractor g, BiomeTiles.Tile t, double sx, double sy, double size, float u0, float u1, float v0, float v1) {
        var tex = t.texture();
        if (tex == null) return;
        g.pose().pushMatrix();
        g.pose().translate((float) sx, (float) sy);
        g.pose().scale((float) (size / 64.0));
        g.blit(tex.getTextureView(), tex.getSampler(), 0, 0, 64, 64, u0, u1, v0, v1);
        g.pose().popMatrix();
    }

    private void drawGrid(GuiGraphicsExtractor g) {
        double scale = MapState.scale;
        int[] steps = {16, 64, 256, 512, 1024, 2048, 4096, 8192, 16384, 32768, 65536};
        int step = steps[steps.length - 1];
        for (int s : steps) {
            if (s * scale >= 56) {
                step = s;
                break;
            }
        }
        double bx0 = toBlockX(mx0), bx1 = toBlockX(mx1), bz0 = toBlockZ(my0), bz1 = toBlockZ(my1);
        long gx0 = (long) Math.floor(bx0 / step), gx1 = (long) Math.ceil(bx1 / step);
        long gz0 = (long) Math.floor(bz0 / step), gz1 = (long) Math.ceil(bz1 / step);
        for (long i = gx0; i <= gx1; i++) {
            int x = (int) Math.round(toScreenX(i * step));
            g.fill(x, my0, x + 1, my1, i == 0 ? 0x70FFFFFF : 0x22FFFFFF);
        }
        for (long i = gz0; i <= gz1; i++) {
            int y = (int) Math.round(toScreenY(i * step));
            g.fill(mx0, y, mx1, y + 1, i == 0 ? 0x70FFFFFF : 0x22FFFFFF);
        }
        if (ZhivchikSeedMap.config.showLabels) {
            int labelX0 = ZhivchikSeedMap.config.sidebarOpen ? sx1 + 4 : mx0 + 2;
            for (long i = gx0; i <= gx1; i++) {
                int x = (int) Math.round(toScreenX(i * step));
                if (x < labelX0 || x > mx1 - 30) continue;
                g.text(this.font, Long.toString(i * step), x + 2, my1 - 10, 0xA0FFFFFF, true);
            }
            for (long i = gz0; i <= gz1; i++) {
                int y = (int) Math.round(toScreenY(i * step));
                if (y < my0 + 72 || y > my1 - 20) continue;
                g.text(this.font, Long.toString(i * step), mx1 - 4 - this.font.width(Long.toString(i * step)), y + 2, 0xA0FFFFFF, true);
            }
        }
    }

    private record Visible(StructureHit hit, boolean visited, boolean allowed, boolean looted, boolean mine) {}

    private static final int MAX_ITEM_ICONS = 350;
    private final List<Visible> visible = new ArrayList<>();
    private double lastCollectX = Double.NaN, lastCollectZ, lastCollectScale;
    private ResourceKey<Level> lastCollectDim;
    private int framesSinceCollect = 1000;
    private int lastCollectFilter;

    private void collectStructures(SeedWorld world, DimensionGen d) {
        framesSinceCollect++;
        int filter = filterHash();
        boolean moved = MapState.centerX != lastCollectX || MapState.centerZ != lastCollectZ
                || MapState.scale != lastCollectScale || !MapState.viewDim.equals(lastCollectDim) || filter != lastCollectFilter;
        if (!(moved && framesSinceCollect >= 3) && framesSinceCollect < 15) return;
        framesSinceCollect = 0;
        lastCollectX = MapState.centerX;
        lastCollectZ = MapState.centerZ;
        lastCollectScale = MapState.scale;
        lastCollectDim = MapState.viewDim;
        lastCollectFilter = filter;

        visible.clear();
        visibleCounts.clear();
        zoomHints.clear();
        double bx0 = toBlockX(mx0), bx1 = toBlockX(mx1), bz0 = toBlockZ(my0), bz1 = toBlockZ(my1);
        double margin = 40 / MapState.scale;
        double viewChunks = ((bx1 - bx0) / 16.0) * ((bz1 - bz0) / 16.0);
        double cx = mapCx(), cy = mapCy();
        SeedMapConfig.Barrier barrier = Barriers.get(world, MapState.viewDim);
        for (DimensionGen.SetInfo s : d.sets) {
            boolean any = false;
            for (StructureCategory c : s.categories) if (ZhivchikSeedMap.config.isCategoryVisible(c)) any = true;
            if (!any) continue;
            List<StructureHit> hits = new ArrayList<>();
            if (s.rings != null) {
                var f = d.ringHits(s);
                if (f.isDone() && !f.isCompletedExceptionally()) hits.addAll(f.join());
            } else if (s.spread != null) {
                if (viewChunks * s.densityPerChunk() > 5000) {
                    for (StructureCategory c : s.categories) {
                        if (ZhivchikSeedMap.config.isCategoryVisible(c) && !zoomHints.contains(c.name())) zoomHints.add(c.name());
                    }
                    continue;
                }
                int rs = s.regionChunks * 16;
                int rx0 = Math.floorDiv((int) Math.floor(bx0 - margin), rs), rx1 = Math.floorDiv((int) Math.floor(bx1 + margin), rs);
                int rz0 = Math.floorDiv((int) Math.floor(bz0 - margin), rs), rz1 = Math.floorDiv((int) Math.floor(bz1 + margin), rs);
                for (int rz = rz0; rz <= rz1; rz++) {
                    for (int rx = rx0; rx <= rx1; rx++) {
                        double px = toScreenX((rx + 0.5) * rs), py = toScreenY((rz + 0.5) * rs);
                        List<StructureHit> r = d.regionHits(s, rx, rz, Math.hypot(px - cx, py - cy) - 200);
                        if (r != null) hits.addAll(r);
                    }
                }
            } else {
                continue;
            }
            for (StructureHit h : hits) {
                if (!ZhivchikSeedMap.config.isCategoryVisible(h.category)) continue;
                if (h.x < bx0 - margin || h.x > bx1 + margin || h.z < bz0 - margin || h.z > bz1 + margin) continue;
                IntegrityChecker.State st = IntegrityChecker.state(world, MapState.viewDim, h);
                visible.add(new Visible(h, Navigator.isVisited(world, MapState.viewDim, h), barrier == null || barrier.contains(h.x, h.z),
                        st == IntegrityChecker.State.LOOTED, st == IntegrityChecker.State.MINE));
                visibleCounts.merge(h.category, 1, Integer::sum);
            }
        }

        visible.sort(Comparator.comparingInt(v -> v.hit().category.defaultVisible ? 1 : 0));
        buildClusters();
    }

    private record Cluster(double x, double z, List<Visible> members, StructureCategory top, boolean done) {}

    private final List<Cluster> clusters = new ArrayList<>();
    private Cluster hoveredCluster;

    private double clusterPx() {
        if (MapState.scale >= 1.0 / 12) return 20;
        if (MapState.scale >= 1.0 / 40) return 16;
        return 12;
    }

    private void buildClusters() {
        clusters.clear();
        if (!ZhivchikSeedMap.config.clusterMarkers) return;
        Navigator.Target t = Navigator.target();
        double cell = clusterPx() / MapState.scale;
        List<Visible> singles = new ArrayList<>();
        List<double[]> centers = new ArrayList<>();
        List<List<Visible>> groups = new ArrayList<>();
        Map<Long, List<Integer>> grid = new HashMap<>();
        for (int i = visible.size() - 1; i >= 0; i--) {
            Visible v = visible.get(i);
            StructureHit h = v.hit();
            if (t != null && t.dim().equals(MapState.viewDim) && t.x() == h.x && t.z() == h.z) {
                singles.add(v);
                continue;
            }
            long gx = (long) Math.floor(h.x / cell), gz = (long) Math.floor(h.z / cell);
            int found = -1;
            for (long dx = -1; dx <= 1 && found < 0; dx++) {
                for (long dz = -1; dz <= 1 && found < 0; dz++) {
                    List<Integer> ids = grid.get(((gx + dx) << 32) ^ ((gz + dz) & 0xFFFFFFFFL));
                    if (ids == null) continue;
                    for (int id : ids) {
                        double[] c = centers.get(id);
                        if (Math.abs(c[0] - h.x) < cell && Math.abs(c[1] - h.z) < cell) {
                            found = id;
                            break;
                        }
                    }
                }
            }
            if (found < 0) {
                found = centers.size();
                centers.add(new double[]{h.x, h.z});
                groups.add(new ArrayList<>());
                grid.computeIfAbsent((gx << 32) ^ (gz & 0xFFFFFFFFL), k -> new ArrayList<>()).add(found);
            }
            groups.get(found).add(v);
        }
        for (List<Visible> g : groups) {
            if (g.size() == 1) {
                singles.add(g.get(0));
                continue;
            }
            double sx = 0, sz = 0;
            Map<StructureCategory, Integer> counts = new HashMap<>();
            boolean done = true;
            for (Visible v : g) {
                sx += v.hit().x;
                sz += v.hit().z;
                counts.merge(v.hit().category, 1, Integer::sum);
                if (!v.visited()) done = false;
            }
            StructureCategory top = counts.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
            clusters.add(new Cluster(sx / g.size(), sz / g.size(), g, top, done));
        }
        singles.sort(Comparator.comparingInt(v -> v.hit().category.defaultVisible ? 1 : 0));
        visible.clear();
        visible.addAll(singles);
    }

    private void drawClusters(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean allowHover) {
        hoveredCluster = null;
        double best = Double.MAX_VALUE;
        boolean mouseInMap = inMap(mouseX, mouseY);
        for (Cluster c : clusters) {
            float sx = (float) toScreenX(c.x() + 0.5), sy = (float) toScreenY(c.z() + 0.5);
            int n = c.members().size();
            float r = (float) Math.min(13, 6 + Math.log(n) / Math.log(2) * 1.4);
            if (sx < mx0 - r || sx > mx1 + r || sy < my0 - r || sy > my1 + r || inSidebar(sx, sy)) continue;
            int alpha = c.done() ? 0x90 : 0xF0;
            MarkerSprite.circle(g, sx, sy, r + 2, Ui.withAlpha(c.top().color, 0x50));
            MarkerSprite.circle(g, sx, sy, r + 1, Ui.withAlpha(c.top().color, alpha));
            MarkerSprite.circle(g, sx, sy, r - 1, c.done() ? 0xE0202630 : 0xE0101418);
            String label = n > 999 ? (n / 1000) + "k" : Integer.toString(n);
            g.text(this.font, label, Math.round(sx - this.font.width(label) / 2f), Math.round(sy - 3.5f), c.done() ? Ui.MUTED : 0xFFFFFFFF, false);
            if (allowHover && mouseInMap) {
                double dd = (sx - mouseX) * (double) (sx - mouseX) + (sy - mouseY) * (double) (sy - mouseY);
                if (dd <= (r + 2) * (r + 2) && dd < best) {
                    best = dd;
                    hoveredCluster = c;
                }
            }
        }
        if (hoveredCluster != null) {
            float sx = (float) toScreenX(hoveredCluster.x() + 0.5), sy = (float) toScreenY(hoveredCluster.z() + 0.5);
            float r = (float) Math.min(13, 6 + Math.log(hoveredCluster.members().size()) / Math.log(2) * 1.4);
            MarkerSprite.circle(g, sx, sy, r + 4, 0x40FFFFFF);
        }
    }

    private void drawClusterTooltip(GuiGraphicsExtractor g, Cluster c, int mouseX, int mouseY) {
        Map<StructureCategory, Integer> counts = new HashMap<>();
        for (Visible v : c.members()) counts.merge(v.hit().category, 1, Integer::sum);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(L.t("zsm.cluster.title", c.members().size())).withColor(0xE6EDF3));
        counts.entrySet().stream().sorted(Map.Entry.<StructureCategory, Integer>comparingByValue().reversed()).limit(6)
                .forEach(e -> lines.add(Component.literal(L.t("zsm.cluster.row", e.getKey().name(), e.getValue())).withColor(e.getKey().color & 0xFFFFFF)));
        if (counts.size() > 6) lines.add(Component.literal("…").withColor(0x8B98A5));
        lines.add(Component.literal(L.t("zsm.cluster.hint")).withColor(0x8B98A5));
        g.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
    }

    private void zoomIntoCluster(Cluster c) {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (Visible v : c.members()) {
            minX = Math.min(minX, v.hit().x);
            maxX = Math.max(maxX, v.hit().x);
            minZ = Math.min(minZ, v.hit().z);
            maxZ = Math.max(maxZ, v.hit().z);
        }
        double span = Math.max(Math.max(maxX - minX, maxZ - minZ), 1);
        double fit = Math.min(mx1 - mx0, my1 - my0) * 0.5 / span;
        double target = Math.max(MapState.scale * 2.5, Math.min(fit, MapState.scale * 16));
        MapState.flyTo((minX + maxX) / 2, (minZ + maxZ) / 2, target, mx1 - mx0);
    }

    private int filterHash() {
        int h = ZhivchikSeedMap.config.hiddenCategories == null ? 0 : ZhivchikSeedMap.config.hiddenCategories.hashCode();
        h = h * 31 + ZhivchikSeedMap.config.visited.size();
        h = h * 31 + ZhivchikSeedMap.config.looted.size();
        h = h * 31 + ZhivchikSeedMap.config.lootedMine.size();
        h = h * 31 + (ZhivchikSeedMap.config.clusterMarkers ? 1 : 0);
        SeedWorld w = WorldManager.get();
        h = h * 31 + SharedVisited.count(w);
        SeedMapConfig.Barrier b = Barriers.get(w, MapState.viewDim);
        if (b != null) h = h * 31 + b.minX + 7 * b.maxX + 13 * b.minZ + 17 * b.maxZ;
        return h;
    }

    private void drawBarrier(GuiGraphicsExtractor g, SeedWorld world) {
        SeedMapConfig.Barrier b = Barriers.get(world, MapState.viewDim);
        if (b == null) return;
        int x0 = (int) Math.round(toScreenX(b.minX)), x1 = (int) Math.round(toScreenX(b.maxX + 1));
        int z0 = (int) Math.round(toScreenY(b.minZ)), z1 = (int) Math.round(toScreenY(b.maxZ + 1));
        int shade = 0x70000000;
        int cx0 = Math.max(mx0, Math.min(mx1, x0)), cx1 = Math.max(mx0, Math.min(mx1, x1));
        int cz0 = Math.max(my0, Math.min(my1, z0)), cz1 = Math.max(my0, Math.min(my1, z1));
        g.fill(mx0, my0, mx1, cz0, shade);
        g.fill(mx0, cz1, mx1, my1, shade);
        g.fill(mx0, cz0, cx0, cz1, shade);
        g.fill(cx1, cz0, mx1, cz1, shade);
        g.outline(x0 - 1, z0 - 1, x1 - x0 + 2, z1 - z0 + 2, 0xFFFF5555);
        g.outline(x0, z0, x1 - x0, z1 - z0, 0x80FF5555);
    }

    private void drawStructures(GuiGraphicsExtractor g, DimensionGen d, SeedWorld world, int mouseX, int mouseY) {
        float r;
        float iconScale;
        if (MapState.scale >= 1.0 / 12) {
            r = 9;
            iconScale = 1f;
        } else if (MapState.scale >= 1.0 / 40) {
            r = 7;
            iconScale = 0.75f;
        } else {
            r = 4;
            iconScale = 0f;
        }

        drawClusters(g, mouseX, mouseY, true);
        boolean icons = iconScale > 0 && visible.size() <= MAX_ITEM_ICONS;
        if (!icons) r = visible.size() > 400 ? 3 : Math.min(r, 5);
        Navigator.Target target = Navigator.target();
        double best = 11 * 11;
        boolean mouseInMap = inMap(mouseX, mouseY);
        for (Visible v : visible) {
            StructureHit h = v.hit();
            float sx = (float) toScreenX(h.x + 0.5), sy = (float) toScreenY(h.z + 0.5);
            if (sx < mx0 - r || sx > mx1 + r || sy < my0 - r || sy > my1 + r) continue;

            if (inSidebar(sx, sy)) continue;
            boolean isTarget = target != null && target.dim().equals(MapState.viewDim) && target.x() == h.x && target.z() == h.z;
            int alpha = v.allowed() ? (v.visited() ? 0x80 : 0xE8) : 0x50;
            if (isTarget) {
                float pulse = (float) (2 + 2 * Math.sin(System.currentTimeMillis() / 180.0));
                MarkerSprite.circle(g, sx, sy, r + 3 + pulse, Ui.withAlpha(Ui.ACCENT, 0x60));
            }
            MarkerSprite.circle(g, sx, sy, r + 1, isTarget ? Ui.ACCENT : Ui.withAlpha(h.category.color, alpha));
            if (icons) {
                MarkerSprite.circle(g, sx, sy, r, v.allowed() ? 0xD0101418 : 0xA0101418);
                g.pose().pushMatrix();
                g.pose().translate(sx - 8 * iconScale, sy - 8 * iconScale);
                g.pose().scale(iconScale);
                g.item(h.category.iconStack(), 0, 0);
                g.pose().popMatrix();
                if (v.visited() || !v.allowed()) {
                    MarkerSprite.circle(g, sx, sy, r, 0x90101418);
                }
                if (v.mine()) g.text(this.font, "✔", Math.round(sx) - 3, Math.round(sy) - 4, Ui.ACCENT, true);
                else if (v.looted()) g.text(this.font, "✖", Math.round(sx) - 3, Math.round(sy) - 4, Ui.BAD, true);
                else if (v.visited()) g.text(this.font, "✔", Math.round(sx) - 3, Math.round(sy) - 4, Ui.GOOD, true);
            } else if (v.visited()) {
                MarkerSprite.circle(g, sx, sy, Math.max(1.5f, r - 2), v.mine() ? 0xE04FD1FF : v.looted() ? 0xE0C0392B : 0xC0101418);
            }
            if (mouseInMap) {
                double dd = (sx - mouseX) * (double) (sx - mouseX) + (sy - mouseY) * (double) (sy - mouseY);
                if (dd < best) {
                    best = dd;
                    hovered = h;
                    hoveredCluster = null;
                }
            }
        }
        if (hovered != null) {
            d.requestDetails(hovered);
            float sx = (float) toScreenX(hovered.x + 0.5), sy = (float) toScreenY(hovered.z + 0.5);
            StructureHit.Details det = hovered.details;
            if (det != null && MapState.scale >= 1.0 / 4) {
                int x0 = (int) Math.round(toScreenX(det.minX())), z0 = (int) Math.round(toScreenY(det.minZ()));
                int x1 = (int) Math.round(toScreenX(det.maxX() + 1)), z1 = (int) Math.round(toScreenY(det.maxZ() + 1));
                g.outline(x0, z0, Math.max(1, x1 - x0), Math.max(1, z1 - z0), Ui.withAlpha(hovered.category.color, 0xC0));
            }
            MarkerSprite.circle(g, sx, sy, r + 3, 0x50FFFFFF);
            if (!icons) {
                g.pose().pushMatrix();
                g.pose().translate(sx - 8, sy - 26);
                g.item(hovered.category.iconStack(), 0, 0);
                g.pose().popMatrix();
            }
        }

        if (target != null && target.hit() == null && target.dim().equals(MapState.viewDim)) {
            float sx = (float) toScreenX(target.x() + 0.5), sy = (float) toScreenY(target.z() + 0.5);
            MarkerSprite.circle(g, sx, sy, 5, 0xFF000000);
            MarkerSprite.circle(g, sx, sy, 4, Ui.ACCENT);
        }
    }

    private void drawTargetLine(GuiGraphicsExtractor g, Minecraft mc) {
        Navigator.Target t = Navigator.target();
        if (t == null || mc.player == null || mc.level == null) return;
        if (!t.dim().equals(MapState.viewDim) || !dimOf(mc.level.dimension()).equals(MapState.viewDim)) return;
        double x0 = toScreenX(mc.player.getX()), y0 = toScreenY(mc.player.getZ());
        double x1 = toScreenX(t.x() + 0.5), y1 = toScreenY(t.z() + 0.5);
        double len = Math.hypot(x1 - x0, y1 - y0);
        if (len < 2) return;
        int dashes = (int) Math.min(400, len / 4);
        long phase = System.currentTimeMillis() / 60 % 2;
        for (int i = 0; i < dashes; i++) {
            if ((i + phase) % 2 == 1) continue;
            double f = i / (double) dashes;
            int x = (int) Math.round(x0 + (x1 - x0) * f), y = (int) Math.round(y0 + (y1 - y0) * f);
            g.fill(x, y, x + 2, y + 2, 0xC04FD1FF);
        }
    }

    private void drawPlayer(GuiGraphicsExtractor g, Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        if (!dimOf(mc.level.dimension()).equals(MapState.viewDim)) return;
        float sx = (float) toScreenX(mc.player.getX()), sy = (float) toScreenY(mc.player.getZ());
        Ui.arrow(g, sx, sy, mc.player.getYRot() + 180f, 5, 0xFFFFFFFF, 0xFF000000);
    }

    private void updateCursorBiome(DimensionGen d, int mouseX, int mouseY) {
        if (!inMap(mouseX, mouseY)) {
            cursorBlockX = Integer.MIN_VALUE;
            return;
        }
        int bx = (int) Math.floor(toBlockX(mouseX)), bz = (int) Math.floor(toBlockZ(mouseY));
        if (bx == cursorBlockX && bz == cursorBlockZ) return;
        cursorBlockX = bx;
        cursorBlockZ = bz;
        Holder<Biome> b = d.biomeAt(bx, ZhivchikSeedMap.config.biomeY, bz);
        cursorBiome = b.unwrapKey().map(k -> {
            Identifier id = k.identifier();
            return Component.translatable("biome." + id.getNamespace() + "." + id.getPath()).getString();
        }).orElse("?");
    }

    private void drawStatusBar(GuiGraphicsExtractor g, SeedWorld world, int mouseX, int mouseY) {
        int y = this.height - 14;
        StringBuilder left = new StringBuilder();
        if (cursorBlockX != Integer.MIN_VALUE && world != null) {
            left.append("X ").append(cursorBlockX).append("  Z ").append(cursorBlockZ).append("  ·  ").append(cursorBiome);
        } else {
            left.append(L.t("zsm.seedmapscreen.61"));
        }
        g.text(this.font, Ui.trim(this.font, left.toString(), this.width / 2 + 40), 6, y, Ui.MUTED, false);

        StringBuilder right = new StringBuilder();
        int pending = Workers.pending();
        if (pending > 0) right.append("⏳ ").append(pending).append("  ·  ");
        double bpp = 1 / MapState.scale;
        right.append(bpp >= 1 ? L.t("zsm.seedmapscreen.62", Math.round(bpp)) : L.t("zsm.seedmapscreen.63", Math.round(MapState.scale)));
        if (world != null) {
            right.append("  ·  ").append(world.singleplayer ? L.t("zsm.seedmapscreen.64") : L.t("zsm.seedmapscreen.65")).append(world.seed);
        }
        String r = right.toString();
        g.text(this.font, r, this.width - 6 - this.font.width(r), y, pending > 0 ? Ui.WARN : Ui.MUTED, false);
    }

    private void drawStructuresTab(GuiGraphicsExtractor g, SeedWorld world, int mouseX, int mouseY) {
        if (world == null || WorldManager.status() != WorldManager.Status.READY) {
            rowCategories = List.of();
            g.text(this.font, L.t("zsm.seedmapscreen.66"), sx0 + 8, listY0 + 4, Ui.MUTED, false);
            return;
        }
        DimensionGen d = world.dim(MapState.viewDim);
        List<StructureCategory> cats = new ArrayList<>(d.categories());
        cats.sort(Comparator.comparingInt(StructureCategory::order));
        rowCategories = cats;
        int visibleRows = Math.max(1, (listY1 - listY0) / ROW_H);
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, cats.size() - visibleRows)));
        g.enableScissor(sx0 + 1, listY0, sx1 - 1, listY1);
        for (int i = 0; i < visibleRows && i + listScroll < cats.size(); i++) {
            StructureCategory c = cats.get(i + listScroll);
            int y = listY0 + i * ROW_H;
            boolean hover = mouseX >= sx0 && mouseX < sx1 && mouseY >= y && mouseY < y + ROW_H;
            boolean vis = ZhivchikSeedMap.config.isCategoryVisible(c);
            if (hover) g.fill(sx0 + 2, y, sx1 - 2, y + ROW_H, Ui.BG_ROW_HOVER);

            int ex = sx0 + 6, ey = y + 4;
            g.fill(ex, ey, ex + 8, ey + 8, vis ? c.color : 0xFF2B3542);
            g.outline(ex - 1, ey - 1, 10, 10, vis ? 0xFFFFFFFF : 0xFF5A6675);
            g.pose().pushMatrix();
            g.pose().translate(sx0 + 19, y + 2);
            g.pose().scale(0.75f);
            g.item(c.iconStack(), 0, 0);
            g.pose().popMatrix();
            int count = visibleCounts.getOrDefault(c, 0);
            String cnt = count > 0 ? Integer.toString(count) : "";
            int nameW = SIDEBAR_W - 58 - this.font.width(cnt);
            g.text(this.font, Ui.trim(this.font, c.name(), nameW), sx0 + 34, y + 4, vis ? Ui.TEXT : Ui.MUTED, false);
            g.text(this.font, cnt, sx1 - 22 - this.font.width(cnt), y + 4, Ui.MUTED, false);
            boolean goHover = hover && mouseX >= sx1 - 18;
            g.text(this.font, "➜", sx1 - 14, y + 4, goHover ? Ui.ACCENT : 0xFF5A6675, false);
            if (goHover && menu == null) g.setTooltipForNextFrame(this.font, Component.literal(L.t("zsm.seedmapscreen.67", c.name())), mouseX, mouseY);
        }
        g.disableScissor();
        if (cats.size() > visibleRows) {
            int trackH = listY1 - listY0;
            int barH = Math.max(12, trackH * visibleRows / cats.size());
            int barY = listY0 + (trackH - barH) * listScroll / Math.max(1, cats.size() - visibleRows);
            g.fill(sx1 - 3, barY, sx1 - 1, barY + barH, Ui.ACCENT_DIM);
        }
    }

    private void drawTargetTab(GuiGraphicsExtractor g, SeedWorld world, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        int x = sx0 + 8, y = sy0 + 30;
        Navigator.Target t = Navigator.target();
        if (t == null) {
            if (Navigator.isSearching()) {
                g.text(this.font, L.t("zsm.seedmapscreen.68", Navigator.searchLabel()), x, y, Ui.WARN, false);
            } else {
                g.textWithWordWrap(this.font, Component.literal(L.t("zsm.seedmapscreen.69")), x, y, SIDEBAR_W - 16, Ui.MUTED, false);
            }
        } else {
            int accent = t.category() != null ? t.category().color : Ui.ACCENT;
            Ui.panel(g, sx0 + 4, y - 4, sx1 - 4, y + 66, Ui.BG_SOFT, Ui.BORDER);
            g.fill(sx0 + 5, y - 3, sx0 + 7, y + 65, accent);
            if (t.category() != null) g.item(t.category().iconStack(), x + 2, y);
            g.text(this.font, Ui.trim(this.font, t.title(), SIDEBAR_W - 40), x + 22, y + 1, Ui.TEXT, false);
            g.text(this.font, HudRenderer.dimName(t.dim().identifier().getPath()), x + 22, y + 11, Ui.MUTED, false);
            g.text(this.font, "X " + t.x() + "  Y " + t.y() + "  Z " + t.z(), x + 2, y + 24, Ui.TEXT, false);
            if (Navigator.isSearching()) {
                g.text(this.font, L.t("zsm.seedmapscreen.70"), x + 2, y + 35, Ui.WARN, false);
            } else if (mc.player != null && mc.level != null && mc.level.dimension().equals(t.dim())) {
                g.text(this.font, L.t("zsm.seedmapscreen.71", Ui.formatDistance(t.distTo(mc.player.getX(), mc.player.getZ()))), x + 2, y + 35, Ui.ACCENT, false);
            }
            StructureHit h = t.hit();
            if (h != null) {
                if (world != null) world.dim(t.dim()).requestDetails(h);
                StructureHit.Details det = h.details;
                if (det != null) {
                    g.text(this.font, L.t("zsm.seedmapscreen.72", (det.maxX() - det.minX() + 1), (det.maxZ() - det.minZ() + 1), det.pieces()), x + 2, y + 46, Ui.MUTED, false);
                    String extra = extraInfo(h, det);
                    if (!extra.isEmpty()) g.text(this.font, Ui.trim(this.font, extra, SIDEBAR_W - 16), x + 2, y + 57, Ui.WARN, false);
                } else {
                    g.text(this.font, L.t("zsm.seedmapscreen.73"), x + 2, y + 46, Ui.MUTED, false);
                }
            }
        }
        drawArrivalLabel(g, mouseX, mouseY);

        List<StructureHit> up = Navigator.upcoming();
        int y2 = listY0 - 12;
        Ui.sectionTitle(g, this.font, L.t("zsm.seedmapscreen.74"), sx0 + 6, y2, SIDEBAR_W - 12);
        if (up.isEmpty()) {
            g.text(this.font, "—", sx0 + 8, y2 + 14, Ui.MUTED, false);
            return;
        }
        double px = mc.player != null ? mc.player.getX() : 0, pz = mc.player != null ? mc.player.getZ() : 0;
        int rows = Math.max(0, (listY1 - listY0) / ROW_H);
        for (int i = 0; i < rows && i < up.size(); i++) {
            StructureHit h = up.get(i);
            int yy = listY0 + i * ROW_H;
            boolean hover = mouseX >= sx0 && mouseX < sx1 && mouseY >= yy && mouseY < yy + ROW_H;
            if (hover) g.fill(sx0 + 2, yy, sx1 - 2, yy + ROW_H, Ui.BG_ROW_HOVER);
            g.pose().pushMatrix();
            g.pose().translate(sx0 + 6, yy + 2);
            g.pose().scale(0.75f);
            g.item(h.category.iconStack(), 0, 0);
            g.pose().popMatrix();
            String dist = Ui.formatDistance(Math.sqrt(h.distSqr(px, pz)));
            g.text(this.font, h.x + ", " + h.z, sx0 + 22, yy + 4, Ui.TEXT, false);
            g.text(this.font, dist, sx1 - 6 - this.font.width(dist), yy + 4, Ui.MUTED, false);
        }
    }

    private static String extraInfo(StructureHit h, StructureHit.Details det) {
        if (h.category == StructureCategory.END_CITY_SHIP) return L.t("zsm.seedmapscreen.75");
        if (h.category == StructureCategory.END_CITY) return L.t("zsm.seedmapscreen.76");
        if (h.category == StructureCategory.VILLAGE && det.zombieVillage()) return L.t("zsm.seedmapscreen.77");
        if (h.category == StructureCategory.STRONGHOLD && det.hasPortal()) return L.t("zsm.seedmapscreen.78", det.portalY());
        return "";
    }

    private void drawWorldTab(GuiGraphicsExtractor g, SeedWorld world) {
        Minecraft mc = Minecraft.getInstance();
        int x = sx0 + 8, y = sy0 + 30;
        if (!mc.hasSingleplayerServer()) {
            g.text(this.font, L.t("zsm.seedmapscreen.79"), x - 4, y, Ui.MUTED, false);
        } else {
            if (world != null) g.text(this.font, L.t("zsm.seedmapscreen.82", world.seed), x - 4, y, Ui.TEXT, false);
        }
        g.text(this.font, L.t("zsm.seedmapscreen.83"), x - 4, biomeRowY - 10, Ui.MUTED, false);
        g.centeredText(this.font, "Y " + ZhivchikSeedMap.config.biomeY, (sx0 + sx1) / 2, biomeRowY + 5, Ui.TEXT);

        int iy = listY0 + 2;
        List<String> lines = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        switch (WorldManager.status()) {
            case READY -> {
                if (world != null) {
                    int[] c = markCounts(world);
                    lines.add(L.t("zsm.seedmapscreen.84", c[0], c[1]));
                    colors.add(Ui.TEXT);
                    lines.add(L.t("zsm.seedmapscreen.85", c[2]));
                    colors.add(Ui.ACCENT);
                }
            }
            case LOADING -> {
                lines.add(L.t("zsm.seedmapscreen.86"));
                colors.add(Ui.WARN);
            }
            case NEED_SEED -> {
                lines.add(L.t("zsm.seedmapscreen.87"));
                colors.add(Ui.WARN);
            }
            case ERROR -> {
                lines.add(L.t("zsm.seedmapscreen.88", WorldManager.error()));
                colors.add(Ui.BAD);
            }
            default -> {
                lines.add(L.t("zsm.seedmapscreen.60"));
                colors.add(Ui.MUTED);
            }
        }
        if (ZhivchikSeedMap.config.syncUrl.isBlank()) {
            lines.add(L.t("zsm.seedmapscreen.89"));
            colors.add(Ui.MUTED);
        } else if (!ZhivchikSeedMap.config.syncEnabled) {
            lines.add(L.t("zsm.seedmapscreen.90"));
            colors.add(Ui.MUTED);
        } else if (world == null || world.shareId() == null) {
            lines.add(L.t("zsm.seedmapscreen.91"));
            colors.add(Ui.MUTED);
        } else if (SharedVisited.status().isEmpty()) {
            lines.add(L.t("zsm.seedmapscreen.92"));
            colors.add(Ui.WARN);
        } else if (SharedVisited.isOk()) {
            lines.add(L.t("zsm.seedmapscreen.93", SharedVisited.count(world)));
            colors.add(Ui.GOOD);
        } else {
            lines.add(L.t("zsm.seedmapscreen.94", SharedVisited.status()));
            colors.add(Ui.BAD);
        }
        for (int i = 0; i < lines.size() && iy + 9 <= sy1 - 2; i++, iy += 11) {
            g.text(this.font, Ui.trim(this.font, lines.get(i), SIDEBAR_W - 10), x - 4, iy, colors.get(i), false);
        }
    }

    private static int[] markCounts(SeedWorld w) {
        String prefix = w.key + "|";
        int visited = 0, looted = 0, mine = 0;
        for (String s : ZhivchikSeedMap.config.visited) if (s.startsWith(prefix)) visited++;
        for (String s : ZhivchikSeedMap.config.looted) if (s.startsWith(prefix)) looted++;
        for (String s : ZhivchikSeedMap.config.lootedMine) if (s.startsWith(prefix)) mine++;
        return new int[]{visited, looted, mine};
    }

    private void drawHoverTooltip(GuiGraphicsExtractor g, SeedWorld world, StructureHit h, int mouseX, int mouseY) {
        Minecraft mc = Minecraft.getInstance();
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(h.title()).withColor(h.category.color & 0xFFFFFF));
        lines.add(Component.literal("X " + h.x + "  Y " + h.y + "  Z " + h.z).withColor(0xE6EDF3));
        if (mc.player != null && mc.level != null && dimOf(mc.level.dimension()).equals(MapState.viewDim)) {
            lines.add(Component.literal(L.t("zsm.seedmapscreen.71", Ui.formatDistance(Math.sqrt(h.distSqr(mc.player.getX(), mc.player.getZ()))))).withColor(0x4FD1FF));
        }
        StructureHit.Details det = h.details;
        if (det != null) {
            String extra = extraInfo(h, det);
            if (!extra.isEmpty()) lines.add(Component.literal(extra).withColor(0xFFC857));
            lines.add(Component.literal(L.t("zsm.seedmapscreen.95", (det.maxX() - det.minX() + 1), (det.maxY() - det.minY() + 1), (det.maxZ() - det.minZ() + 1))).withColor(0x8B98A5));
        }
        if (world != null) {
            IntegrityChecker.State st = IntegrityChecker.state(world, MapState.viewDim, h);
            if (st == IntegrityChecker.State.MINE) {
                lines.add(Component.literal(L.t("zsm.seedmapscreen.96")).withColor(0x4FD1FF));
            } else if (st == IntegrityChecker.State.LOOTED) {
                lines.add(Component.literal(L.t("zsm.seedmapscreen.97")).withColor(0xFF6B6B));
            } else if (st == IntegrityChecker.State.INTACT) {
                lines.add(Component.literal(L.t("zsm.seedmapscreen.98")).withColor(0x57E389));
            }
            if (Navigator.isVisitedLocally(world, MapState.viewDim, h)) {
                lines.add(Component.literal(L.t("zsm.seedmapscreen.99")).withColor(0x57E389));
            } else if (SharedVisited.isVisited(world, MapState.viewDim, h.x, h.z)) {
                String by = SharedVisited.visitedBy(world, MapState.viewDim, h.x, h.z);
                lines.add(Component.literal(L.t("zsm.seedmapscreen.100", (by == null || by.isEmpty() ? L.t("zsm.seedmapscreen.101") : by))).withColor(0x57E389));
            }
            String integrity = IntegrityChecker.details(h);
            if (!integrity.isEmpty()) lines.add(Component.literal(integrity).withColor(0x8B98A5));
            if (!Barriers.allowed(world, MapState.viewDim, h.x, h.z)) {
                lines.add(Component.literal(L.t("zsm.seedmapscreen.102")).withColor(0xFF6B6B));
            }
        }
        lines.add(Component.literal(L.t("zsm.seedmapscreen.103")).withColor(0x8B98A5));
        g.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (menu != null) {
            int idx = menuIndexAt(event.x(), event.y());
            List<MenuItem> items = menu;
            menu = null;
            if (idx >= 0) items.get(idx).action().run();
            return true;
        }
        if (super.mouseClicked(event, doubleClick)) return true;
        double x = event.x(), y = event.y();
        if (seedField != null && !seedField.isMouseOver(x, y)) seedField.setFocused(false);
        if (realmField != null && !realmField.isMouseOver(x, y)) realmField.setFocused(false);
        if (inSidebar(x, y)) {
            handleSidebarClick(x, y, event.button());
            return true;
        }
        if (!inMap(x, y)) return false;
        SeedWorld world = WorldManager.get();
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            dragging = true;
            MapState.stop();
            dragMoved = false;
            dragTotal = 0;
            return true;
        }
        if (world == null) return true;
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (hovered == null && hoveredCluster != null) zoomIntoCluster(hoveredCluster);
            else if (hovered != null) openStructureMenu(world, hovered, x, y);
            else openMapMenu(world, (int) Math.floor(toBlockX(x)), (int) Math.floor(toBlockZ(y)), x, y);
            return true;
        }
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            if (hovered != null) copy(hovered.x + " " + hovered.y + " " + hovered.z);
            else copy((int) Math.floor(toBlockX(x)) + " ~ " + (int) Math.floor(toBlockZ(y)));
            return true;
        }
        return true;
    }

    private void soloCategory(StructureCategory c) {
        boolean alreadySolo = ZhivchikSeedMap.config.isCategoryVisible(c);
        for (StructureCategory k : rowCategories) {
            if (k != c && ZhivchikSeedMap.config.isCategoryVisible(k)) alreadySolo = false;
        }
        if (alreadySolo) {
            setAllVisible(true);
            banner("§a" + L.t("zsm.seedmapscreen.104"));
        } else {
            for (StructureCategory k : rowCategories) ZhivchikSeedMap.config.setCategoryVisible(k, k == c);
            ZhivchikSeedMap.config.save();
            banner(L.t("zsm.seedmapscreen.105", c.name()));
        }
    }

    private record MenuItem(String label, int color, Runnable action) {}

    private List<MenuItem> menu;
    private String menuTitle = "";
    private int menuX, menuY, menuW;

    private static final int MENU_ROW = 13;

    private void openMenu(String title, List<MenuItem> items, double x, double y) {
        int w = this.font.width(title);
        for (MenuItem it : items) w = Math.max(w, this.font.width(it.label()));
        menuW = w + 16;
        int h = 16 + items.size() * MENU_ROW;
        menuX = (int) Math.min(x + 2, this.width - menuW - 4);
        menuY = (int) Math.min(y + 2, this.height - h - 4);
        menuTitle = title;
        menu = items;
    }

    private int menuIndexAt(double x, double y) {
        if (menu == null || x < menuX || x >= menuX + menuW) return -1;
        int idx = (int) Math.floor((y - menuY - 14) / MENU_ROW);
        return y >= menuY + 14 && idx >= 0 && idx < menu.size() ? idx : -1;
    }

    private void drawMenu(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int h = 16 + menu.size() * MENU_ROW;
        Ui.panel(g, menuX, menuY, menuX + menuW, menuY + h, 0xF0101419, Ui.ACCENT_DIM);
        g.text(this.font, menuTitle, menuX + 8, menuY + 4, Ui.MUTED, false);
        g.fill(menuX + 4, menuY + 13, menuX + menuW - 4, menuY + 14, Ui.BORDER);
        int hover = menuIndexAt(mouseX, mouseY);
        for (int i = 0; i < menu.size(); i++) {
            int ry = menuY + 14 + i * MENU_ROW;
            if (i == hover) g.fill(menuX + 2, ry, menuX + menuW - 2, ry + MENU_ROW, Ui.BG_ROW_HOVER);
            MenuItem it = menu.get(i);
            g.text(this.font, it.label(), menuX + 8, ry + 3, it.color(), false);
        }
    }

    private void openStructureMenu(SeedWorld world, StructureHit h, double x, double y) {
        ResourceKey<Level> dim = MapState.viewDim;
        Minecraft mc = Minecraft.getInstance();
        List<MenuItem> items = new ArrayList<>();
        items.add(new MenuItem(L.t("zsm.seedmapscreen.106"), Ui.ACCENT, () -> {
            Navigator.setTarget(world, dim, h);
            world.dim(dim).requestDetails(h);
            banner(L.t("zsm.seedmapscreen.107", h.title(), h.x, h.z));
        }));
        IntegrityChecker.State st = IntegrityChecker.state(world, dim, h);
        if (st != IntegrityChecker.State.MINE) {
            items.add(new MenuItem(L.t("zsm.seedmapscreen.96"), Ui.ACCENT, () -> {
                Navigator.mark(mc, world, dim, h, Navigator.Mark.MINE);
                banner(L.t("zsm.seedmapscreen.108", h.title()));
            }));
        }
        if (st != IntegrityChecker.State.LOOTED) {
            items.add(new MenuItem(L.t("zsm.seedmapscreen.109"), Ui.BAD, () -> {
                Navigator.mark(mc, world, dim, h, Navigator.Mark.LOOTED);
                banner(L.t("zsm.seedmapscreen.110", h.title()));
            }));
        }
        boolean visited = Navigator.isVisited(world, dim, h);
        if (!visited || st.looted()) {
            items.add(new MenuItem(L.t("zsm.seedmapscreen.111"), Ui.WARN, () -> {
                Navigator.mark(mc, world, dim, h, Navigator.Mark.VISITED);
                banner(L.t("zsm.seedmapscreen.112", h.title()));
            }));
        }
        if (visited || st.looted()) {
            items.add(new MenuItem(L.t("zsm.seedmapscreen.113"), Ui.TEXT, () -> {
                Navigator.mark(mc, world, dim, h, Navigator.Mark.CLEAR);
                banner(L.t("zsm.seedmapscreen.114", h.title()));
            }));
        }
        items.add(new MenuItem(L.t("zsm.seedmapscreen.115"), Ui.TEXT, () -> copy(h.x + " " + h.y + " " + h.z)));
        items.add(new MenuItem(L.t("zsm.seedmapscreen.116"), Ui.TEXT, () -> soloCategory(h.category)));
        openMenu(h.title() + "  " + h.x + ", " + h.z, items, x, y);
    }

    private void openMapMenu(SeedWorld world, int bx, int bz, double x, double y) {
        ResourceKey<Level> dim = MapState.viewDim;
        List<MenuItem> items = new ArrayList<>();
        items.add(new MenuItem(L.t("zsm.seedmapscreen.117"), Ui.ACCENT, () -> {
            Navigator.setCustomTarget(world, dim, bx, bz);
            banner(L.t("zsm.seedmapscreen.118", bx, bz));
        }));
        items.add(new MenuItem(L.t("zsm.seedmapscreen.115"), Ui.TEXT, () -> copy(bx + " ~ " + bz)));
        openMenu("X " + bx + "  Z " + bz, items, x, y);
    }

    private void handleSidebarClick(double x, double y, int button) {
        SeedWorld world = WorldManager.get();
        if (world == null || y < listY0 || y >= listY1) return;
        int idx = (int) ((y - listY0) / ROW_H);
        Minecraft mc = Minecraft.getInstance();
        if (tab == Tab.STRUCTURES) {
            int i = idx + listScroll;
            if (i < 0 || i >= rowCategories.size()) return;
            StructureCategory c = rowCategories.get(i);
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                soloCategory(c);
                if (x < sx1 - 18) return;
            }
            if (x >= sx1 - 18) {
                double ox = MapState.centerX, oz = MapState.centerZ;
                if (mc.player != null && mc.level != null && dimOf(mc.level.dimension()).equals(MapState.viewDim)) {
                    ox = mc.player.getX();
                    oz = mc.player.getZ();
                }
                Navigator.findAndSet(mc, world, MapState.viewDim, c, ox, oz, false);
                banner(L.t("zsm.seedmapscreen.119", c.name()));
            } else {
                ZhivchikSeedMap.config.setCategoryVisible(c, !ZhivchikSeedMap.config.isCategoryVisible(c));
                ZhivchikSeedMap.config.save();
            }
        } else if (tab == Tab.TARGET) {
            List<StructureHit> up = Navigator.upcoming();
            if (idx < 0 || idx >= up.size()) return;
            StructureHit h = up.get(idx);
            Navigator.Target t = Navigator.target();
            ResourceKey<Level> dim = t != null ? t.dim() : MapState.viewDim;
            Navigator.setTarget(world, dim, h);
            MapState.flyTo(h.x, h.z, MapState.scale, mx1 - mx0);
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging) {
            MapState.centerX -= dx / MapState.scale;
            MapState.centerZ -= dy / MapState.scale;
            dragTotal += Math.abs(dx) + Math.abs(dy);
            if (dragTotal > 3) dragMoved = true;
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragging && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            dragging = false;
            if (!dragMoved && hovered == null && hoveredCluster != null) {
                zoomIntoCluster(hoveredCluster);
                return true;
            }
            if (!dragMoved && hovered != null) {
                SeedWorld world = WorldManager.get();
                if (world != null) {
                    Navigator.setTarget(world, MapState.viewDim, hovered);
                    world.dim(MapState.viewDim).requestDetails(hovered);
                    if (!Barriers.allowed(world, MapState.viewDim, hovered.x, hovered.z)) {
                        banner(L.t("zsm.seedmapscreen.120", hovered.title(), hovered.x, hovered.z));
                    } else {
                        banner(L.t("zsm.seedmapscreen.107", hovered.title(), hovered.x, hovered.z));
                    }
                }
            }
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (inSidebar(x, y)) {
            if (y >= listY0 && y < listY1) listScroll = Math.max(0, listScroll - (int) Math.signum(scrollY));
            return true;
        }
        if (inMap(x, y) && scrollY != 0) {
            zoomAt(Math.pow(1.25, scrollY), x, y);
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (menu != null && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            menu = null;
            return true;
        }
        if (realmField != null && realmField.isFocused()) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                realmField.setFocused(false);
                return true;
            }
            return super.keyPressed(event);
        }
        if (seedField != null && seedField.isFocused()) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                applySeed();
                return true;
            }
            return super.keyPressed(event);
        }
        double pan = 60 / MapState.scale;
        if (event.key() >= GLFW.GLFW_KEY_RIGHT && event.key() <= GLFW.GLFW_KEY_UP) MapState.stop();
        switch (event.key()) {
            case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> zoomAt(1.6, mapCx(), mapCy());
            case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> zoomAt(1 / 1.6, mapCx(), mapCy());
            case GLFW.GLFW_KEY_SPACE -> centerOnPlayer();
            case GLFW.GLFW_KEY_LEFT -> MapState.centerX -= pan;
            case GLFW.GLFW_KEY_RIGHT -> MapState.centerX += pan;
            case GLFW.GLFW_KEY_UP -> MapState.centerZ -= pan;
            case GLFW.GLFW_KEY_DOWN -> MapState.centerZ += pan;
            case GLFW.GLFW_KEY_N -> Navigator.next(Minecraft.getInstance(), false);
            default -> {
                return super.keyPressed(event);
            }
        }
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
