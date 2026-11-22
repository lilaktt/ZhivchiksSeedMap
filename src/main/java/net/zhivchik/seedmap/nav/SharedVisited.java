package net.zhivchik.seedmap.nav;

import net.zhivchik.seedmap.L;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.engine.SeedMapLog;
import net.zhivchik.seedmap.engine.SeedWorld;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class SharedVisited {
    private static final Gson GSON = new Gson();
    private static final long PULL_INTERVAL_MS = 20_000;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private static final Map<String, Map<String, String>> DATA = new ConcurrentHashMap<>();

    private static final Map<String, java.util.Set<String>> LOOTED = new ConcurrentHashMap<>();
    private static final Map<String, Long> SINCE = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> UPLOADED_LOCAL = new ConcurrentHashMap<>();

    private static volatile boolean inFlight;

    private static volatile String streamFor;
    private static volatile long lastPull;
    private static volatile String status = "";
    private static volatile boolean ok;

    private SharedVisited() {}

    private static String key(ResourceKey<Level> dim, int x, int z) {
        return dim.identifier() + "|" + x + "|" + z;
    }

    public static boolean configured() {
        return ZhivchikSeedMap.config.syncEnabled && !ZhivchikSeedMap.config.syncUrl.isBlank();
    }

    public static boolean isVisited(SeedWorld w, ResourceKey<Level> dim, int x, int z) {
        String id = w.shareId();
        if (id == null || !ZhivchikSeedMap.config.syncEnabled) return false;
        Map<String, String> m = DATA.get(id);
        return m != null && m.containsKey(key(dim, x, z));
    }

    public static boolean isLooted(SeedWorld w, ResourceKey<Level> dim, int x, int z) {
        String id = w.shareId();
        if (id == null || !ZhivchikSeedMap.config.syncEnabled) return false;
        java.util.Set<String> s = LOOTED.get(id);
        return s != null && s.contains(key(dim, x, z));
    }

    public static String visitedBy(SeedWorld w, ResourceKey<Level> dim, int x, int z) {
        String id = w.shareId();
        if (id == null) return null;
        Map<String, String> m = DATA.get(id);
        return m == null ? null : m.get(key(dim, x, z));
    }

    public static int count(SeedWorld w) {
        String id = w == null ? null : w.shareId();
        if (id == null) return 0;
        Map<String, String> m = DATA.get(id);
        return m == null ? 0 : m.size();
    }

    public static String status() {
        return status;
    }

    public static boolean isOk() {
        return ok;
    }

    public static void tick(Minecraft mc, SeedWorld w) {
        if (w == null || w.shareId() == null || !configured()) {
            if (streamFor != null) {
                FirebaseSync.stop();
                streamFor = null;
            }
            return;
        }
        if (FirebaseSync.isFirebase(ZhivchikSeedMap.config.syncUrl)) {
            String id = w.shareId();
            if (UPLOADED_LOCAL.putIfAbsent(id, true) == null) uploadLocal(mc, w);
            FirebaseSync.ensureStream(id);
            streamFor = id;
            return;
        }
        if (inFlight) return;
        long now = System.currentTimeMillis();
        if (now - lastPull < PULL_INTERVAL_MS) return;
        lastPull = now;
        String id = w.shareId();
        if (!UPLOADED_LOCAL.containsKey(id)) {
            UPLOADED_LOCAL.put(id, true);
            uploadLocal(mc, w);
        }
        pull(id);
    }

    public static void refreshNow() {
        lastPull = 0;
    }

    private static void pull(String id) {
        long since = SINCE.getOrDefault(id, 0L);
        String url = base() + "/api/visited?world=" + URLEncoder.encode(id, StandardCharsets.UTF_8) + "&since=" + since;
        HttpRequest req;
        try {
            req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("X-Zhivchik-Token", ZhivchikSeedMap.config.syncToken)
                    .GET().build();
        } catch (IllegalArgumentException e) {
            fail(L.t("zsm.sharedvisited.1"));
            return;
        }
        inFlight = true;
        HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).whenComplete((resp, err) -> {
            try {
                if (err != null) {
                    fail(L.t("zsm.sharedvisited.2"));
                    return;
                }
                if (resp.statusCode() != 200) {
                    fail(L.t("zsm.sharedvisited.3", resp.statusCode()));
                    return;
                }
                JsonObject body = GSON.fromJson(resp.body(), JsonObject.class);
                Map<String, String> m = DATA.computeIfAbsent(id, k -> new ConcurrentHashMap<>());
                JsonArray items = body.getAsJsonArray("items");
                for (JsonElement e : items) {
                    JsonObject o = e.getAsJsonObject();
                    String k = o.get("dim").getAsString() + "|" + o.get("x").getAsInt() + "|" + o.get("z").getAsInt();
                    m.put(k, o.has("by") ? o.get("by").getAsString() : "");
                    if (o.has("cat") && o.get("cat").getAsString().startsWith("looted")) {
                        LOOTED.computeIfAbsent(id, x -> ConcurrentHashMap.newKeySet()).add(k);
                    }
                }

                SINCE.put(id, Math.max(0, body.get("now").getAsLong() - 2000));
                ok = true;
                status = L.t("zsm.sharedvisited.4", m.size());
            } catch (Exception e) {
                fail(L.t("zsm.sharedvisited.5"));
                SeedMapLog.error("Visited sync failed", e);
            } finally {
                inFlight = false;
            }
        });
    }

    private static void fail(String why) {
        ok = false;
        status = why;
    }

    public static boolean isLootedKey(String id, String key) {
        java.util.Set<String> s = LOOTED.get(id);
        return s != null && s.contains(key);
    }

    static void setStatus(boolean good, String text) {
        ok = good;
        status = text;
    }

    static void clearData(String id) {
        DATA.remove(id);
        LOOTED.remove(id);
    }

    public static int countFor(String id) {
        Map<String, String> m = DATA.get(id);
        return m == null ? 0 : m.size();
    }

    static void removeRemote(String id, String key, boolean lootedOnly) {
        java.util.Set<String> s = LOOTED.get(id);
        if (s != null) s.remove(key);
        if (!lootedOnly) {
            Map<String, String> m = DATA.get(id);
            if (m != null) m.remove(key);
        }
    }

    static void applyRemote(String id, String key, String by, boolean looted) {
        DATA.computeIfAbsent(id, k -> new ConcurrentHashMap<>()).merge(key, by, (old, nw) -> old.isEmpty() ? nw : old);
        if (looted) LOOTED.computeIfAbsent(id, k -> ConcurrentHashMap.newKeySet()).add(key);
    }

    public static void unmark(SeedWorld w, ResourceKey<Level> dim, int x, int z, boolean lootedOnly) {
        String id = w.shareId();
        if (id == null) return;
        Map<String, String> m = DATA.get(id);
        if (m != null && !lootedOnly) m.remove(key(dim, x, z));
        java.util.Set<String> s = LOOTED.get(id);
        if (s != null) s.remove(key(dim, x, z));
        if (configured() && FirebaseSync.isFirebase(ZhivchikSeedMap.config.syncUrl)) {
            FirebaseSync.remove(id, dim.identifier().toString(), x, z, lootedOnly);
        }
    }

    public static void push(Minecraft mc, SeedWorld w, ResourceKey<Level> dim, int x, int z, String category) {
        String id = w.shareId();
        if (id == null || !configured()) return;
        String nick = mc.getUser() != null ? mc.getUser().getName() : "";
        DATA.computeIfAbsent(id, k -> new ConcurrentHashMap<>()).put(key(dim, x, z), nick);
        if (category != null && category.startsWith("looted")) {
            LOOTED.computeIfAbsent(id, k -> ConcurrentHashMap.newKeySet()).add(key(dim, x, z));
        }
        JsonObject item = new JsonObject();
        item.addProperty("dim", dim.identifier().toString());
        item.addProperty("x", x);
        item.addProperty("z", z);
        item.addProperty("cat", category == null ? "" : category);
        item.addProperty("by", nick);
        send(id, List.of(item));
    }

    private static void uploadLocal(Minecraft mc, SeedWorld w) {
        String prefix = w.key + "|";
        String nick = mc.getUser() != null ? mc.getUser().getName() : "";
        List<JsonObject> items = new ArrayList<>();
        for (String v : ZhivchikSeedMap.config.visited) {
            if (!v.startsWith(prefix)) continue;
            String[] p = v.substring(prefix.length()).split("\\|");
            if (p.length != 3) continue;
            try {
                JsonObject o = new JsonObject();
                o.addProperty("dim", p[0]);
                o.addProperty("x", Integer.parseInt(p[1]));
                o.addProperty("z", Integer.parseInt(p[2]));
                o.addProperty("cat", ZhivchikSeedMap.config.looted.contains(v) ? "looted" : "");
                o.addProperty("by", nick);
                items.add(o);
            } catch (NumberFormatException ignored) {
            }
        }
        for (int i = 0; i < items.size(); i += 400) {
            send(w.shareId(), items.subList(i, Math.min(items.size(), i + 400)));
        }
    }

    private static void send(String id, List<JsonObject> items) {
        if (items.isEmpty()) return;
        if (FirebaseSync.isFirebase(ZhivchikSeedMap.config.syncUrl)) {
            List<String[]> rows = new ArrayList<>();
            for (JsonObject o : items) {
                rows.add(new String[]{o.get("dim").getAsString(), Integer.toString(o.get("x").getAsInt()),
                        Integer.toString(o.get("z").getAsInt()), o.get("by").getAsString(), o.get("cat").getAsString()});
            }
            FirebaseSync.pushBatch(id, rows);
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("world", id);
        JsonArray arr = new JsonArray();
        items.forEach(arr::add);
        body.add("items", arr);
        HttpRequest req;
        try {
            req = HttpRequest.newBuilder(URI.create(base() + "/api/visited"))
                    .timeout(Duration.ofSeconds(10))
                    .header("X-Zhivchik-Token", ZhivchikSeedMap.config.syncToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException e) {
            fail(L.t("zsm.sharedvisited.1"));
            return;
        }
        HTTP.sendAsync(req, HttpResponse.BodyHandlers.discarding()).whenComplete((resp, err) -> {
            if (err != null || resp.statusCode() != 200) {
                fail(err != null ? L.t("zsm.firebasesync.2") : L.t("zsm.sharedvisited.3", resp.statusCode()));
            }
        });
    }

    private static String base() {
        String u = ZhivchikSeedMap.config.syncUrl.trim();
        return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }

    public static void reconfigure() {
        DATA.clear();
        LOOTED.clear();
        SINCE.clear();
        UPLOADED_LOCAL.clear();
        reset();
    }

    public static void reset() {
        lastPull = 0;
        status = "";
        FirebaseSync.stop();
        streamFor = null;
    }
}
