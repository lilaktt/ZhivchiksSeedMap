package net.zhivchik.seedmap.nav;

import net.zhivchik.seedmap.L;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.engine.DimensionGen;
import net.zhivchik.seedmap.engine.SeedWorld;
import net.zhivchik.seedmap.engine.StructureHit;
import net.zhivchik.seedmap.gui.Ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class LootAlerts {
    public enum Status {
        LOOTED(Ui.BAD), MINE(Ui.ACCENT), INTACT(Ui.GOOD), VISITED(Ui.WARN), UNCHECKED(Ui.MUTED);

        public final int color;

        Status(int color) {
            this.color = color;
        }

        public String label() {
            return L.t("zsm.status." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    public record Near(StructureHit hit, Status status, String by, double dist) {}

    private record Banner(String title, String sub, int color, long start, long duration) {}

    static final int RADIUS = 384, ANNOUNCE = 256;
    private static final int MAX_ROWS = 4;

    private static volatile List<Near> nearby = List.of();
    private static volatile Banner banner;
    private static final Set<String> ANNOUNCED = ConcurrentHashMap.newKeySet();
    private static String worldKey = "";

    private LootAlerts() {}

    public static Status status(SeedWorld w, ResourceKey<Level> dim, StructureHit h) {
        IntegrityChecker.State s = IntegrityChecker.state(w, dim, h);
        if (s == IntegrityChecker.State.MINE) return Status.MINE;
        if (s == IntegrityChecker.State.LOOTED) return Status.LOOTED;
        if (s == IntegrityChecker.State.INTACT) return Status.INTACT;
        if (Navigator.isVisited(w, dim, h)) return Status.VISITED;
        return Status.UNCHECKED;
    }

    public static List<Near> nearby() {
        return nearby;
    }

    static void tick(Minecraft mc, SeedWorld w) {
        if (!w.key.equals(worldKey)) {
            worldKey = w.key;
            ANNOUNCED.clear();
        }
        if (!ZhivchikSeedMap.config.lootAlerts || mc.player == null || mc.level == null) {
            nearby = List.of();
            return;
        }
        ResourceKey<Level> dim = mc.level.dimension();
        if (!w.hasDim(dim) || !w.dim(dim).level.equals(dim)) {
            nearby = List.of();
            return;
        }
        DimensionGen d = w.dim(dim);
        double px = mc.player.getX(), pz = mc.player.getZ();
        Navigator.Target t = Navigator.target();
        List<Near> out = new ArrayList<>();
        for (StructureHit h : Navigator.nearbyHits(d, px, pz, RADIUS)) {
            boolean isTarget = t != null && t.hit() == h;
            if (!h.category.defaultVisible && !isTarget) continue;
            if (!ZhivchikSeedMap.config.isCategoryVisible(h.category) && !isTarget) continue;
            Status s = status(w, dim, h);
            String by = s == Status.UNCHECKED ? null : SharedVisited.visitedBy(w, dim, h.x, h.z);
            double dist = Math.sqrt(h.distSqr(px, pz));
            out.add(new Near(h, s, by, dist));
            if (s == Status.LOOTED && dist <= ANNOUNCE) announce(w, dim, h, by, null);
        }
        out.sort(Comparator.comparingDouble(Near::dist));
        nearby = out.size() > MAX_ROWS ? List.copyOf(out.subList(0, MAX_ROWS)) : List.copyOf(out);

        if (t != null && t.hit() != null && t.dim().equals(dim) && status(w, dim, t.hit()) == Status.LOOTED) {
            announce(w, dim, t.hit(), SharedVisited.visitedBy(w, dim, t.x(), t.z()), null);
        }
    }

    static void announce(SeedWorld w, ResourceKey<Level> dim, StructureHit h, String by, String reason) {
        if (!ZhivchikSeedMap.config.lootAlerts) return;
        if (!ANNOUNCED.add(Navigator.visitedKey(w.key, dim, h.x, h.z))) return;
        String sub = reason != null ? reason : by != null && !by.isEmpty() ? L.t("zsm.lootalerts.1", by) : L.t("zsm.lootalerts.2");
        boolean next = ZhivchikSeedMap.config.autoNext;
        show(L.t("zsm.lootalerts.3", h.title()), L.t("zsm.lootalerts.4", sub, (next ? L.t("zsm.lootalerts.5") : L.t("zsm.lootalerts.6"))), Ui.BAD);
        Minecraft mc = Minecraft.getInstance();
        if (ZhivchikSeedMap.config.sounds) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.8f, 0.7f));
        }
    }

    static void announceMine(SeedWorld w, ResourceKey<Level> dim, StructureHit h, String sub) {
        ANNOUNCED.add(Navigator.visitedKey(w.key, dim, h.x, h.z));
        if (!ZhivchikSeedMap.config.lootAlerts) return;
        boolean next = ZhivchikSeedMap.config.autoNext;
        show(L.t("zsm.lootalerts.7", h.title()), sub + (next ? L.t("zsm.lootalerts.8") : ""), Ui.ACCENT);
        Minecraft mc = Minecraft.getInstance();
        if (ZhivchikSeedMap.config.sounds) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2f, 0.5f));
        }
    }

    public static void show(String title, String sub, int color) {
        banner = new Banner(title, sub == null ? "" : sub, color, System.currentTimeMillis(), 6000);
    }

    public static void reset() {
        nearby = List.of();
        banner = null;
        ANNOUNCED.clear();
        worldKey = "";
    }

    static void renderBanner(GuiGraphicsExtractor g, Minecraft mc) {
        Banner b = banner;
        if (b == null) return;
        long age = System.currentTimeMillis() - b.start;
        if (age > b.duration + 500) {
            banner = null;
            return;
        }
        float in = Math.min(1f, age / 320f), out = Math.min(1f, Math.max(0f, (b.duration + 500 - age) / 500f));
        float a = Math.min(in, out);
        Font font = mc.font;
        int sw = mc.getWindow().getGuiScaledWidth(), sh = mc.getWindow().getGuiScaledHeight();
        float scale = 1.5f;
        int tw = (int) (font.width(b.title) * scale), sw2 = font.width(b.sub);
        int w = Math.max(tw, sw2) + 36, h = 38;

        int x = (sw - w) / 2, y = sh / 2 + 14;
        int alpha = (int) (a * 230);

        float pop = easeOutBack(in) * (0.92f + 0.08f * out);
        g.pose().pushMatrix();
        g.pose().translate(sw / 2f, y + h / 2f);
        g.pose().scale(pop, pop);
        g.pose().translate(-sw / 2f, -(y + h / 2f));
        float pulse = (float) (0.5 + 0.5 * Math.sin(age / 160.0));
        Ui.panel(g, x, y, x + w, y + h, Ui.withAlpha(0x140A0E, alpha), Ui.withAlpha(b.color & 0xFFFFFF, (int) (a * (150 + 105 * pulse))));
        g.fill(x + 1, y + 1, x + 4, y + h - 1, Ui.withAlpha(b.color & 0xFFFFFF, alpha));
        int ta = Math.max(4, (int) (a * 255));
        g.pose().pushMatrix();
        g.pose().translate(sw / 2f - tw / 2f, y + 6);
        g.pose().scale(scale, scale);
        g.text(font, b.title, 0, 0, Ui.withAlpha(b.color & 0xFFFFFF, ta), true);
        g.pose().popMatrix();
        g.text(font, b.sub, (sw - sw2) / 2, y + 25, Ui.withAlpha(0xE6EDF3, ta), false);

        float sweep = Math.min(1f, Math.max(0f, (age - 250) / 600f));
        if (sweep > 0 && sweep < 1) {
            int sx = x + Math.round((w + 40) * sweep) - 20;
            for (int i = 0; i < 16; i++) {
                int cx = sx + i;
                if (cx > x + 1 && cx < x + w - 1) g.fill(cx, y + 1, cx + 1, y + h - 1, Ui.withAlpha(0xFFFFFF, (8 - Math.abs(i - 8)) * 5));
            }
        }
        g.pose().popMatrix();
    }

    private static float easeOutBack(float t) {
        t = Math.max(0f, Math.min(1f, t));
        float c1 = 1.70158f, c3 = c1 + 1, u = t - 1;
        return 1 + c3 * u * u * u + c1 * u * u;
    }

    static int renderNearby(GuiGraphicsExtractor g, Minecraft mc, int x, int y, int minWidth) {
        List<Near> list = nearby;
        if (list.isEmpty() || !ZhivchikSeedMap.config.nearbyPanel || mc.player == null) return 0;
        Font font = mc.font;
        int chipW = 0;
        for (Status s : Status.values()) chipW = Math.max(chipW, font.width(s.label()) + 8);
        int w = minWidth;
        for (Near n : list) w = Math.max(w, chipW + font.width(n.hit().title()) + font.width(Ui.formatDistance(n.dist())) + 40);
        int h = 12 + list.size() * 13 + 2;
        Ui.panel(g, x, y, x + w, y + h, 0xD00F141B, Ui.BORDER);
        g.text(font, L.t("zsm.seedmapscreen.43"), x + 6, y + 3, Ui.MUTED, false);
        int ry = y + 13;
        for (Near n : list) {
            Status s = n.status();
            int glow = s == Status.LOOTED ? (int) (0x30 + 0x30 * (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 220.0))) : 0x40;
            Ui.panel(g, x + 4, ry, x + 4 + chipW, ry + 11, Ui.withAlpha(s.color & 0xFFFFFF, glow), Ui.withAlpha(s.color & 0xFFFFFF, 0xC0));
            g.text(font, s.label(), x + 4 + (chipW - font.width(s.label())) / 2, ry + 2, s.color, false);
            String d = Ui.formatDistance(n.dist());
            int tx = x + chipW + 9;
            String title = Ui.trim(font, n.hit().title(), w - chipW - font.width(d) - 32);
            g.text(font, title, tx, ry + 2, s == Status.LOOTED || s == Status.MINE ? Ui.MUTED : Ui.TEXT, false);
            if (s == Status.LOOTED) g.fill(tx, ry + 6, tx + font.width(title), ry + 7, Ui.withAlpha(0xFF6B6B, 0xA0));
            g.text(font, d, x + w - 16 - font.width(d), ry + 2, Ui.MUTED, false);
            double dx = n.hit().x + 0.5 - mc.player.getX(), dz = n.hit().z + 0.5 - mc.player.getZ();
            double rel = Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYRot();
            rel = ((rel % 360) + 540) % 360 - 180;
            Ui.arrow(g, x + w - 8, ry + 5.5f, (float) rel, 3, s.color, 0xFF000000);
            ry += 13;
        }
        return h;
    }
}
