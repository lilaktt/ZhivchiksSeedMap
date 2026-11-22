package net.zhivchik.seedmap.engine;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.nav.RealmDetector;

import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;

public final class WorldManager {
    public enum Status { NO_WORLD, NEED_SEED, LOADING, READY, ERROR }

    private static volatile SeedWorld current;
    private static String loadingKey;
    private static CompletableFuture<SeedWorld> loading;
    private static String failedKey;
    private static volatile String error;
    private static volatile Status status = Status.NO_WORLD;
    private static volatile int generation;

    private WorldManager() {}

    public static Status status() {
        return status;
    }

    public static String error() {
        return error;
    }

    public static int generation() {
        return generation;
    }

    public static SeedWorld get() {
        SeedWorld w = current;
        return w != null && !w.isClosed() ? w : null;
    }

    public static String serverId(Minecraft mc) {
        ServerData d = mc.getCurrentServer();
        if (d != null && d.ip != null && !d.ip.isBlank()) return d.ip.trim().toLowerCase();
        return "unknown";
    }

    public static String seedText(Minecraft mc) {
        return ZhivchikSeedMap.config.serverSeeds.getOrDefault(serverId(mc), "");
    }

    public static String preset(Minecraft mc) {
        return ZhivchikSeedMap.config.serverPresets.getOrDefault(serverId(mc), "normal");
    }

    public static OptionalLong parseSeed(String text) {
        if (text == null) return OptionalLong.empty();
        return WorldOptions.parseSeed(text.trim());
    }

    public static String mpKey(String serverId, String realm, long seed, String preset) {
        return "mp|" + serverId + (realm == null || realm.isEmpty() ? "" : "@" + realm) + "|" + seed + "|" + preset;
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            if (current != null || loading != null) reset();
            failedKey = null;
            status = Status.NO_WORLD;
            return;
        }
        IntegratedServer server = mc.getSingleplayerServer();
        String key;
        long seedValue = 0;
        String preset = "normal";
        if (server != null) {
            if (server.overworld() == null) return;
            key = "sp|" + server.getWorldData().getLevelName() + "|" + server.overworld().getSeed();
        } else {
            OptionalLong seed = parseSeed(seedText(mc));
            if (seed.isEmpty()) {
                if (current != null || loading != null) reset();
                status = Status.NEED_SEED;
                return;
            }
            seedValue = seed.getAsLong();
            preset = preset(mc);

            String realm = RealmDetector.current(mc);
            key = mpKey(serverId(mc), realm, seedValue, preset);
        }

        if (loading != null && key.equals(loadingKey)) {
            if (!loading.isDone()) {
                status = Status.LOADING;
                return;
            }
            try {
                current = loading.join();
                status = Status.READY;
                error = null;
            } catch (Exception e) {
                Throwable cause = e;
                while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
                SeedMapLog.error("Failed to prepare world generator", cause);
                error = cause.getClass().getSimpleName() + ": " + cause.getMessage();
                failedKey = key;
                status = Status.ERROR;
            }
            loading = null;
            loadingKey = null;
            return;
        }
        SeedWorld w = current;
        if (w != null && w.key.equals(key)) {
            status = Status.READY;
            return;
        }
        if (key.equals(failedKey)) {
            status = Status.ERROR;
            return;
        }

        reset();
        loadingKey = key;
        status = Status.LOADING;
        if (server != null) {
            loading = CompletableFuture.completedFuture(SeedWorld.fromServer(key, server));
        } else {
            long s = seedValue;
            String p = preset;
            String k = key;
            loading = CompletableFuture.supplyAsync(() -> {
                try {
                    return SeedWorld.vanilla(k, s, p);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }, r -> {
                Thread t = new Thread(r, "Zhivchik-SeedMap-Loader");
                t.setDaemon(true);
                t.start();
            });
        }
    }

    public static void reset() {
        Workers.clearQueue();
        generation++;
        SeedWorld old = current;
        current = null;
        CompletableFuture<SeedWorld> l = loading;
        loading = null;
        loadingKey = null;
        error = null;
        if (old != null) old.close();
        if (l != null) l.thenAccept(SeedWorld::close);
    }

    public static void invalidate() {
        failedKey = null;
        reset();
    }
}
