package net.zhivchik.seedmap.nav;

import net.zhivchik.seedmap.L;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.engine.SeedMapLog;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

public final class FirebaseSync {
    private static final Gson GSON = new Gson();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private record Keys(String node, SecretKeySpec key) {}

    private static final Map<String, Keys> KEYS = new ConcurrentHashMap<>();

    private static volatile String streamId;
    private static volatile Thread streamThread;
    private static volatile Stream<String> openLines;
    private static volatile long nextConnectAt;
    private static volatile int backoffMs = 2000;
    private static volatile int generation;

    private FirebaseSync() {}

    public static boolean isFirebase(String url) {
        return url.contains("firebaseio.com") || url.contains("firebasedatabase.app");
    }

    private static Keys keys(String shareId) {
        String secret = ZhivchikSeedMap.config.syncSecret == null ? "" : ZhivchikSeedMap.config.syncSecret;
        return KEYS.computeIfAbsent(secret + "\u0000" + shareId, k -> {
            byte[] node = sha256("seedmap-node|" + secret + "|" + shareId);
            byte[] key = sha256("seedmap-key|" + secret + "|" + shareId);
            return new Keys(HexFormat.of().formatHex(node).substring(0, 32), new SecretKeySpec(key, "AES"));
        });
    }

    public static String dataPath() {
        return "/seedmap/" + pathKey() + "/v1";
    }

    public static String pathKey() {
        String secret = ZhivchikSeedMap.config.syncSecret == null ? "" : ZhivchikSeedMap.config.syncSecret;
        if (secret.isBlank()) return "open";
        return "k" + HexFormat.of().formatHex(sha256("seedmap-path|" + secret)).substring(0, 40);
    }

    public static String rulesJson(java.util.List<String> extraOpenNodes) {
        String cond = "$key === '" + pathKey() + "'";
        String validate = "newData.isString() && newData.val().length < 1024";
        JsonObject entry = new JsonObject();
        entry.add("v", rule(".validate", validate));
        entry.add("l", rule(".validate", validate));
        JsonObject other = new JsonObject();
        other.addProperty(".validate", false);
        entry.add("$other", other);
        JsonObject world = new JsonObject();
        world.add("$entry", entry);
        JsonObject v1 = new JsonObject();
        v1.add("$world", world);
        JsonObject key = new JsonObject();
        key.addProperty(".read", cond);
        key.addProperty(".write", cond);
        key.add("v1", v1);
        JsonObject seedmap = new JsonObject();
        seedmap.add("$key", key);
        JsonObject rules = new JsonObject();
        for (String n : extraOpenNodes) {
            JsonObject open = new JsonObject();
            open.addProperty(".read", true);
            open.addProperty(".write", true);
            rules.add(n, open);
        }
        rules.add("seedmap", seedmap);
        JsonObject root = new JsonObject();
        root.add("rules", rules);
        return new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root);
    }

    private static JsonObject rule(String name, String value) {
        JsonObject o = new JsonObject();
        o.addProperty(name, value);
        return o;
    }

    public static String nodeFor(String shareId) {
        return keys(shareId).node();
    }

    private static String entryId(Keys k, String entryKey) {
        return HexFormat.of().formatHex(sha256(k.node() + "|" + entryKey)).substring(0, 24);
    }

    private static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static String encrypt(String shareId, JsonObject o) {
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, keys(shareId).key(), new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(GSON.toJson(o).getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static JsonObject decrypt(String shareId, String data) {
        try {
            byte[] all = Base64.getDecoder().decode(data);
            if (all.length < 12 + 16) return null;
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, keys(shareId).key(), new GCMParameterSpec(128, all, 0, 12));
            byte[] plain = c.doFinal(all, 12, all.length - 12);
            return GSON.fromJson(new String(plain, StandardCharsets.UTF_8), JsonObject.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static String base() {
        String u = ZhivchikSeedMap.config.syncUrl.trim();
        return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }

    private static JsonObject payload(String dim, int x, int z, String nick, String cat) {
        JsonObject o = new JsonObject();
        o.addProperty("d", dim);
        o.addProperty("x", x);
        o.addProperty("z", z);
        o.addProperty("b", nick);
        o.addProperty("c", cat == null ? "" : cat);
        return o;
    }

    public static void push(String shareId, String dim, int x, int z, String nick, String cat) {
        pushBatch(shareId, List.<String[]>of(new String[]{dim, Integer.toString(x), Integer.toString(z), nick, cat == null ? "" : cat}));
    }

    static void pushBatch(String shareId, List<String[]> items) {
        if (items.isEmpty()) return;
        Keys k = keys(shareId);
        JsonObject body = new JsonObject();
        for (String[] it : items) {
            String key = it[0] + "|" + it[1] + "|" + it[2];
            String field = it[4].startsWith("looted") ? "l" : "v";
            body.addProperty(entryId(k, key) + "/" + field,
                    encrypt(shareId, payload(it[0], Integer.parseInt(it[1]), Integer.parseInt(it[2]), it[3], it[4])));
        }
        send(k.node(), GSON.toJson(body), 0);
    }

    public static void remove(String shareId, String dim, int x, int z, boolean lootedOnly) {
        Keys k = keys(shareId);
        String id = entryId(k, dim + "|" + x + "|" + z);
        JsonObject body = new JsonObject();
        if (!lootedOnly) body.add(id + "/v", com.google.gson.JsonNull.INSTANCE);
        body.add(id + "/l", com.google.gson.JsonNull.INSTANCE);
        send(k.node(), GSON.toJson(body), 0);
    }

    private static void send(String node, String json, int attempt) {
        HttpRequest req;
        try {
            req = HttpRequest.newBuilder(URI.create(base() + dataPath() + "/" + node + ".json"))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/json")
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException e) {
            SharedVisited.setStatus(false, L.t("zsm.firebasesync.1"));
            return;
        }
        HTTP.sendAsync(req, HttpResponse.BodyHandlers.discarding()).whenComplete((resp, err) -> {
            if (err == null && resp.statusCode() == 200) return;
            boolean retry = attempt < 4 && (err != null || resp.statusCode() >= 500 || resp.statusCode() == 429);
            if (retry) {
                long delay = 3000L << attempt;
                java.util.concurrent.CompletableFuture.delayedExecutor(delay, java.util.concurrent.TimeUnit.MILLISECONDS)
                        .execute(() -> send(node, json, attempt + 1));
            } else {
                SharedVisited.setStatus(false, err != null ? L.t("zsm.firebasesync.2") : L.t("zsm.firebasesync.3", resp.statusCode()));
            }
        });
    }

    private static volatile long lastLineAt;

    public static void ensureStream(String shareId) {
        Thread t = streamThread;
        if (shareId.equals(streamId) && t != null && t.isAlive()) {
            if (lastLineAt == 0 || System.currentTimeMillis() - lastLineAt < 90_000) return;
            stop();
            streamId = shareId;
            nextConnectAt = 0;
        }
        if (!shareId.equals(streamId)) {
            stop();
            nextConnectAt = 0;
            backoffMs = 2000;
        }
        if (System.currentTimeMillis() < nextConnectAt) return;
        streamId = shareId;
        int gen = ++generation;
        Thread th = new Thread(() -> run(shareId, gen), "Zhivchik-SeedMap-Firebase");
        th.setDaemon(true);
        streamThread = th;
        lastLineAt = System.currentTimeMillis();
        th.start();
    }

    public static void resetBackoff() {
        nextConnectAt = 0;
        backoffMs = 2000;
    }

    public static void stop() {
        generation++;
        streamId = null;
        Stream<String> s = openLines;
        openLines = null;
        if (s != null) {
            try {
                s.close();
            } catch (Exception ignored) {
            }
        }
        Thread t = streamThread;
        streamThread = null;
        if (t != null) t.interrupt();
    }

    private static final java.util.Set<String> MIGRATED = ConcurrentHashMap.newKeySet();

    private static void migrateLegacy(String shareId) {
        String legacy = "/seedmap/v1";
        if (legacy.equals(dataPath()) || !MIGRATED.add(shareId)) return;
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(base() + legacy + "/" + keys(shareId).node() + ".json"))
                    .timeout(Duration.ofSeconds(15)).GET().build();
            HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200 || resp.body() == null || resp.body().equals("null")) return;
            JsonObject entries = GSON.fromJson(resp.body(), JsonObject.class);
            java.util.List<String[]> rows = new java.util.ArrayList<>();
            for (var e : entries.entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                for (var f : e.getValue().getAsJsonObject().entrySet()) {
                    if (!f.getValue().isJsonPrimitive()) continue;
                    JsonObject o = decrypt(shareId, f.getValue().getAsString());
                    if (o == null || !o.has("d")) continue;
                    String cat = o.has("c") ? o.get("c").getAsString() : "";
                    if ("l".equals(f.getKey()) && !cat.startsWith("looted")) cat = "looted:" + cat;
                    rows.add(new String[]{o.get("d").getAsString(), Integer.toString(o.get("x").getAsInt()),
                            Integer.toString(o.get("z").getAsInt()), o.has("b") ? o.get("b").getAsString() : "", cat});
                }
            }
            for (int i = 0; i < rows.size(); i += 200) pushBatch(shareId, rows.subList(i, Math.min(rows.size(), i + 200)));
            if (!rows.isEmpty()) SeedMapLog.info("Firebase: migrated {} legacy marks to the keyed path", rows.size());
        } catch (Exception e) {
            SeedMapLog.LOGGER.warn("Firebase: legacy mark migration failed: {}", e.toString());
        }
    }

    private static void run(String shareId, int gen) {
        migrateLegacy(shareId);
        String node = keys(shareId).node();
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(base() + dataPath() + "/" + node + ".json"))
                    .header("Accept", "text/event-stream")
                    .GET().build();
            HttpResponse<Stream<String>> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofLines());
            if (resp.statusCode() != 200) {
                resp.body().close();
                fail(L.t("zsm.firebasesync.3", resp.statusCode()));
                return;
            }
            openLines = resp.body();
            lastLineAt = System.currentTimeMillis();
            backoffMs = 2000;
            String event = null;
            for (var it = resp.body().iterator(); it.hasNext(); ) {
                if (gen != generation) return;
                String line = it.next();
                lastLineAt = System.currentTimeMillis();
                if (line.startsWith("event:")) {
                    event = line.substring(6).trim();
                } else if (line.startsWith("data:")) {
                    handle(shareId, event, line.substring(5).trim());
                    if ("cancel".equals(event) || "auth_revoked".equals(event)) {
                        fail(L.t("zsm.firebasesync.4"));
                        return;
                    }
                }
            }
            if (gen == generation) fail(L.t("zsm.firebasesync.5"));
        } catch (Exception e) {
            if (gen == generation) {
                SeedMapLog.LOGGER.warn("Firebase: {}", e.toString());
                fail(L.t("zsm.firebasesync.6"));
            }
        }
    }

    private static void fail(String why) {
        SharedVisited.setStatus(false, why);
        nextConnectAt = System.currentTimeMillis() + backoffMs;
        backoffMs = Math.min(60_000, backoffMs * 2);
    }

    private static final Map<String, String> ENTRY_KEYS = new ConcurrentHashMap<>();

    private static void handle(String shareId, String event, String data) {
        if (!"put".equals(event) && !"patch".equals(event)) return;
        JsonObject msg = GSON.fromJson(data, JsonObject.class);
        String path = msg.get("path").getAsString();
        JsonElement payload = msg.get("data");
        if ("put".equals(event) && "/".equals(path)) {
            SharedVisited.clearData(shareId);
            if (payload != null && payload.isJsonObject()) {
                for (var e : payload.getAsJsonObject().entrySet()) applyEntry(shareId, e.getKey(), e.getValue());
            }
        } else {
            String[] parts = path.replaceFirst("^/", "").split("/");
            if (parts.length == 1 && parts[0].isEmpty() && payload != null && payload.isJsonObject()) {
                for (var e : payload.getAsJsonObject().entrySet()) {
                    String[] sub = e.getKey().split("/");
                    if (sub.length == 2) applyField(shareId, sub[0], sub[1], e.getValue());
                    else applyEntry(shareId, e.getKey(), e.getValue());
                }
            } else if (parts.length == 1) {
                applyEntry(shareId, parts[0], payload);
            } else if (parts.length == 2) {
                applyField(shareId, parts[0], parts[1], payload);
            }
        }
        SharedVisited.setStatus(true, L.t("zsm.firebasesync.7", SharedVisited.countFor(shareId)));
    }

    private static void applyEntry(String shareId, String entryId, JsonElement entry) {
        if (entry == null || entry.isJsonNull()) {
            applyField(shareId, entryId, "v", null);
            return;
        }
        if (!entry.isJsonObject()) return;
        for (var e : entry.getAsJsonObject().entrySet()) applyField(shareId, entryId, e.getKey(), e.getValue());
    }

    private static void applyField(String shareId, String entryId, String field, JsonElement value) {
        if (value == null || value.isJsonNull()) {
            String key = ENTRY_KEYS.get(shareId + "|" + entryId);
            if (key != null) SharedVisited.removeRemote(shareId, key, "l".equals(field));
            return;
        }
        if (!value.isJsonPrimitive()) return;
        JsonObject o = decrypt(shareId, value.getAsString());
        if (o == null || !o.has("d") || !o.has("x") || !o.has("z")) return;
        String key = o.get("d").getAsString() + "|" + o.get("x").getAsInt() + "|" + o.get("z").getAsInt();
        ENTRY_KEYS.put(shareId + "|" + entryId, key);
        String by = o.has("b") ? o.get("b").getAsString() : "";
        SharedVisited.applyRemote(shareId, key, by, "l".equals(field));
    }
}
