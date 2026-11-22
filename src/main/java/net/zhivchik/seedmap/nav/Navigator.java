package net.zhivchik.seedmap.nav;

import net.zhivchik.seedmap.L;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.catalog.StructureCategory;
import net.zhivchik.seedmap.engine.DimensionGen;
import net.zhivchik.seedmap.engine.NearestSearch;
import net.zhivchik.seedmap.engine.SeedMapLog;
import net.zhivchik.seedmap.engine.SeedWorld;
import net.zhivchik.seedmap.engine.StructureHit;
import net.zhivchik.seedmap.engine.WorldManager;
import net.zhivchik.seedmap.gui.Ui;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public final class Navigator {
    public record Target(String worldKey, ResourceKey<Level> dim, int x, int y, int z,
                         StructureCategory category, String title, StructureHit hit) {
        public double distTo(double px, double pz) {
            return Math.hypot(x - px, z - pz);
        }
    }

    private static volatile Target target;
    private static volatile boolean searching;
    private static volatile String searchLabel = "";
    private static volatile List<StructureHit> upcoming = List.of();
    private static final AtomicInteger SEARCH_GEN = new AtomicInteger();
    private static boolean arrivedLatch;

    private static volatile boolean manualTarget;

    private Navigator() {}

    public static Target target() {
        return target;
    }

    public static boolean isSearching() {
        return searching;
    }

    public static String searchLabel() {
        return searchLabel;
    }

    public static List<StructureHit> upcoming() {
        return upcoming;
    }

    public static String visitedKey(String worldKey, ResourceKey<Level> dim, int x, int z) {
        return worldKey + "|" + dim.identifier() + "|" + x + "|" + z;
    }

    public static boolean isVisited(SeedWorld w, ResourceKey<Level> dim, StructureHit h) {
        return isVisitedLocally(w, dim, h) || SharedVisited.isVisited(w, dim, h.x, h.z)
                || movedTarget(h) && SharedVisited.isVisited(w, dim, h.startX, h.startZ);
    }

    public static boolean isVisitedLocally(SeedWorld w, ResourceKey<Level> dim, StructureHit h) {
        return ZhivchikSeedMap.config.visited.contains(visitedKey(w.key, dim, h.x, h.z))
                || movedTarget(h) && ZhivchikSeedMap.config.visited.contains(visitedKey(w.key, dim, h.startX, h.startZ));
    }

    private static boolean movedTarget(StructureHit h) {
        return h.startX != h.x || h.startZ != h.z;
    }

    private static boolean candidate(SeedWorld w, ResourceKey<Level> dim, StructureHit h) {
        return !isVisited(w, dim, h) && Barriers.allowed(w, dim, h.x, h.z);
    }

    private static boolean reachedHeight(int structureY, double playerY) {
        return structureY >= 40 || Math.abs(playerY - structureY) <= 32;
    }

    static void markVisited(Minecraft mc, SeedWorld w, ResourceKey<Level> dim, int x, int z, StructureCategory cat) {
        if (ZhivchikSeedMap.config.visited.add(visitedKey(w.key, dim, x, z))) {
            ZhivchikSeedMap.config.save();
        }
        SharedVisited.push(mc, w, dim, x, z, cat != null ? cat.id : "");
    }

    public static void setTarget(SeedWorld w, ResourceKey<Level> dim, StructureHit hit) {
        target = new Target(w.key, dim, hit.x, hit.y, hit.z, hit.category, hit.title(), hit);
        arrivedLatch = false;
        manualTarget = true;
        ZhivchikSeedMap.config.navCategory = hit.category.id;
        ZhivchikSeedMap.config.save();
        refreshUpcoming(w, dim, hit.category, hit.x, hit.z);
    }

    public static void setCustomTarget(SeedWorld w, ResourceKey<Level> dim, int x, int z) {
        target = new Target(w.key, dim, x, 64, z, null, L.t("zsm.navigator.1"), null);
        arrivedLatch = false;
        upcoming = List.of();
    }

    public enum Mark { MINE, LOOTED, VISITED, CLEAR }

    public static void mark(Minecraft mc, SeedWorld w, ResourceKey<Level> dim, StructureHit h, Mark mark) {
        if (w == null || h == null) return;
        String key = visitedKey(w.key, dim, h.x, h.z);
        ZhivchikSeedMap.config.lootedMine.remove(key);
        ZhivchikSeedMap.config.looted.remove(key);
        IntegrityChecker.forget(h);
        switch (mark) {
            case MINE, LOOTED -> {
                ZhivchikSeedMap.config.looted.add(key);
                ZhivchikSeedMap.config.visited.add(key);
                if (mark == Mark.MINE) ZhivchikSeedMap.config.lootedMine.add(key);
                SharedVisited.push(mc, w, dim, h.x, h.z, "looted:" + h.category.id);
            }
            case VISITED -> {
                ZhivchikSeedMap.config.visited.add(key);
                SharedVisited.unmark(w, dim, h.x, h.z, true);
                SharedVisited.push(mc, w, dim, h.x, h.z, h.category.id);
            }
            case CLEAR -> {
                ZhivchikSeedMap.config.visited.remove(key);
                SharedVisited.unmark(w, dim, h.x, h.z, false);
            }
        }
        ZhivchikSeedMap.config.save();
        Target t = target;
        if (t != null && t.hit() == h && mark != Mark.CLEAR && ZhivchikSeedMap.config.autoNext) next(mc, true);
    }

    public static boolean markTargetLooted(Minecraft mc) {
        Target t = target;
        SeedWorld w = WorldManager.get();
        if (t == null || t.hit() == null || w == null || mc.player == null) return false;
        String key = visitedKey(w.key, t.dim(), t.x(), t.z());
        boolean here = mc.level != null && mc.level.dimension().equals(t.dim())
                && t.hit().distSqr(mc.player.getX(), mc.player.getZ()) <= (double) IntegrityChecker.CHECK_RADIUS * IntegrityChecker.CHECK_RADIUS;
        ZhivchikSeedMap.config.looted.add(key);
        ZhivchikSeedMap.config.visited.add(key);
        if (here) ZhivchikSeedMap.config.lootedMine.add(key);
        ZhivchikSeedMap.config.save();
        SharedVisited.push(mc, w, t.dim(), t.x(), t.z(), "looted:" + t.category().id);
        mc.player.sendOverlayMessage(Component.literal((here ? L.t("zsm.navigator.2", t.title()) : L.t("zsm.navigator.3", t.title()))
                + (ZhivchikSeedMap.config.autoNext ? L.t("zsm.navigator.4") : "")));
        if (ZhivchikSeedMap.config.autoNext) next(mc, true);
        else clear();
        return true;
    }

    public static void clear() {
        target = null;
        upcoming = List.of();
        SEARCH_GEN.incrementAndGet();
        searching = false;
    }

    private static int tickCounter;
    private static long arrivalWaitStart;

    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        SeedWorld w = WorldManager.get();
        if (w == null) return;
        SharedVisited.tick(mc, w);
        if (++tickCounter % 20 == 0) autoMarkNearby(mc, w);
        if (tickCounter % 2 == 0) IntegrityChecker.tick(mc, w);
        if (tickCounter % 4 == 1) LootAlerts.tick(mc, w);
        Target t = target;
        if (t == null) return;
        if (!w.key.equals(t.worldKey())) {
            clear();
            return;
        }

        if (tickCounter % 20 == 0 && t.hit() != null && !manualTarget && !searching && ZhivchikSeedMap.config.autoNext
                && !isVisitedLocally(w, t.dim(), t.hit()) && SharedVisited.isVisited(w, t.dim(), t.x(), t.z())) {
            String by = SharedVisited.visitedBy(w, t.dim(), t.x(), t.z());
            mc.player.sendSystemMessage(Component.literal(L.t("zsm.navigator.5", t.title(), (by == null || by.isEmpty() ? L.t("zsm.seedmapscreen.101") : by))));
            LootAlerts.show(L.t("zsm.navigator.6", t.title()), L.t("zsm.navigator.7", (by == null || by.isEmpty() ? L.t("zsm.seedmapscreen.101") : by)), Ui.WARN);
            next(mc, true);
            return;
        }
        if (!mc.level.dimension().equals(t.dim())) return;
        double d = t.distTo(mc.player.getX(), mc.player.getZ());
        int radius = ZhivchikSeedMap.config.arrivalRadius;
        boolean heightOk = t.hit() == null || reachedHeight(t.y(), mc.player.getY());

        if (d <= radius && heightOk && IntegrityChecker.pending(w, t.dim(), t.hit())) {
            if (arrivalWaitStart == 0) arrivalWaitStart = System.currentTimeMillis();
            if (System.currentTimeMillis() - arrivalWaitStart < 5000) return;
        } else {
            arrivalWaitStart = 0;
        }
        if (d <= radius && heightOk) {
            if (!arrivedLatch) {
                arrivedLatch = true;
                onArrive(mc, w, t);
            }
        } else if (d > radius + 8) {
            arrivedLatch = false;
        }
    }

    private static void autoMarkNearby(Minecraft mc, SeedWorld w) {
        ResourceKey<Level> dim = mc.level.dimension();
        if (!w.hasDim(dim) || !w.dim(dim).level.equals(dim)) return;
        DimensionGen d = w.dim(dim);
        double px = mc.player.getX(), pz = mc.player.getZ();
        int r = ZhivchikSeedMap.config.arrivalRadius;
        for (StructureHit h : nearbyHits(d, px, pz, r)) {
            if (!h.category.defaultVisible || !reachedHeight(h.y, mc.player.getY())) continue;
            if (!isVisitedLocally(w, dim, h)) markVisited(mc, w, dim, h.x, h.z, h.category);
        }
    }

    static List<StructureHit> nearbyHits(DimensionGen d, double px, double pz, int r) {
        List<StructureHit> out = new java.util.ArrayList<>();
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
        for (DimensionGen.SetInfo s : d.sets) {
            if (s.spread == null) continue;
            int rs = s.regionChunks * 16;
            for (int rx = Math.floorDiv(bx - r, rs); rx <= Math.floorDiv(bx + r, rs); rx++) {
                for (int rz = Math.floorDiv(bz - r, rs); rz <= Math.floorDiv(bz + r, rs); rz++) {
                    List<StructureHit> hits = d.regionHits(s, rx, rz, 0);
                    if (hits == null) continue;
                    for (StructureHit h : hits) {
                        if (h.distSqr(px, pz) <= (double) r * r) out.add(h);
                    }
                }
            }
        }
        return out;
    }

    private static void onArrive(Minecraft mc, SeedWorld w, Target t) {
        if (t.category() != null) markVisited(mc, w, t.dim(), t.x(), t.z(), t.category());
        if (ZhivchikSeedMap.config.sounds) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.4f, 0.5f));
        }
        if (t.category() == null) {
            mc.player.sendSystemMessage(Component.literal("§b" + L.t("zsm.navigator.8")));
            target = null;
            return;
        }
        mc.player.sendSystemMessage(Component.literal(L.t("zsm.navigator.9", t.title(), t.x(), t.z())));
        if (ZhivchikSeedMap.config.autoNext) {
            next(mc, true);
        }
    }

    public static void next(Minecraft mc, boolean auto) {
        SeedWorld w = WorldManager.get();
        if (w == null || mc.player == null || mc.level == null) {
            if (mc.player != null) mc.player.sendSystemMessage(Component.literal("§b" + L.t("zsm.navigator.10")));
            return;
        }
        Target t = target;
        StructureCategory cat = t != null && t.category() != null ? t.category() : StructureCategory.byId(ZhivchikSeedMap.config.navCategory);
        if (cat == null) cat = StructureCategory.VILLAGE;
        ResourceKey<Level> dim = t != null && t.category() != null ? t.dim() : mc.level.dimension();
        if (t != null && t.category() != null && !auto) {
            if (ZhivchikSeedMap.config.visited.add(visitedKey(w.key, t.dim(), t.x(), t.z()))) {
                ZhivchikSeedMap.config.save();
            }
        }
        if (!w.hasDim(dim) || !w.dim(dim).categories().contains(cat)) {
            mc.player.sendSystemMessage(Component.literal(L.t("zsm.navigator.11", cat.name())));
            return;
        }
        double ox, oz;
        if (mc.level.dimension().equals(dim)) {
            ox = mc.player.getX();
            oz = mc.player.getZ();
        } else if (t != null) {
            ox = t.x();
            oz = t.z();
        } else {
            ox = 0;
            oz = 0;
        }
        findAndSet(mc, w, dim, cat, ox, oz, auto);
    }

    public static void findAndSet(Minecraft mc, SeedWorld w, ResourceKey<Level> dim, StructureCategory cat, double ox, double oz, boolean auto) {
        int gen = SEARCH_GEN.incrementAndGet();
        searching = true;
        searchLabel = cat.name();
        DimensionGen d = w.dim(dim);
        int radius = ZhivchikSeedMap.config.searchRadius;
        Thread th = new Thread(() -> {
            long t0 = System.currentTimeMillis();
            List<StructureHit> res;
            try {
                res = NearestSearch.find(d, cat, ox, oz, radius, 6,
                        h -> candidate(w, dim, h), () -> SEARCH_GEN.get() != gen || w.isClosed());
            } catch (Throwable e) {
                SeedMapLog.error("Search failed", e);
                res = List.of();
            }
            long ms = System.currentTimeMillis() - t0;
            List<StructureHit> result = res;
            mc.execute(() -> {
                if (SEARCH_GEN.get() != gen) return;
                searching = false;
                if (mc.player == null) return;
                if (result.isEmpty()) {
                    target = null;
                    upcoming = List.of();
                    boolean barrier = Barriers.get(w, dim) != null;
                    mc.player.sendSystemMessage(Component.literal(L.t("zsm.navigator.12", cat.name(), Ui.formatDistance(radius), (barrier ? L.t("zsm.navigator.13") : "."))));
                    return;
                }
                StructureHit best = result.get(0);
                target = new Target(w.key, dim, best.x, best.y, best.z, best.category, best.title(), best);
                arrivedLatch = false;
                manualTarget = false;
                upcoming = result.subList(1, result.size());
                ZhivchikSeedMap.config.navCategory = cat.id;
                ZhivchikSeedMap.config.save();
                d.requestDetails(best);
                double dist = Math.hypot(best.x - ox, best.z - oz);
                mc.player.sendSystemMessage(Component.literal(L.t("zsm.navigator.16", (auto ? L.t("zsm.navigator.14") : L.t("zsm.navigator.15")), best.title(), best.x, best.z, Ui.formatDistance(dist), ms)));
                if (ZhivchikSeedMap.config.sounds) {
                    mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2f, 1.0f));
                }
            });
        }, "Zhivchik-SeedMap-Search");
        th.setDaemon(true);
        th.start();
    }

    private static void refreshUpcoming(SeedWorld w, ResourceKey<Level> dim, StructureCategory cat, int fromX, int fromZ) {
        upcoming = List.of();
        int gen = SEARCH_GEN.incrementAndGet();
        searching = false;
        DimensionGen d = w.dim(dim);
        Thread th = new Thread(() -> {
            try {
                List<StructureHit> res = NearestSearch.find(d, cat, fromX, fromZ, ZhivchikSeedMap.config.searchRadius, 6,
                        h -> candidate(w, dim, h) && !(h.x == fromX && h.z == fromZ), () -> SEARCH_GEN.get() != gen || w.isClosed());
                Minecraft.getInstance().execute(() -> {
                    if (SEARCH_GEN.get() == gen) upcoming = res;
                });
            } catch (Throwable e) {
                SeedMapLog.error("Search failed", e);
            }
        }, "Zhivchik-SeedMap-Search");
        th.setDaemon(true);
        th.start();
    }

    public static int clearVisited(SeedWorld w) {
        if (w == null) return 0;
        String prefix = w.key + "|";
        int before = ZhivchikSeedMap.config.visited.size();
        ZhivchikSeedMap.config.visited.removeIf(s -> s.startsWith(prefix));
        ZhivchikSeedMap.config.save();
        return before - ZhivchikSeedMap.config.visited.size();
    }

    public static int visitedCount(SeedWorld w) {
        if (w == null) return 0;
        String prefix = w.key + "|";
        int n = 0;
        for (String s : ZhivchikSeedMap.config.visited) if (s.startsWith(prefix)) n++;
        return n;
    }
}
