package net.zhivchik.seedmap.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.zhivchik.seedmap.gui.SeedMapScreen;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.catalog.StructureCategory;
import net.zhivchik.seedmap.engine.DimensionGen;
import net.zhivchik.seedmap.engine.SeedWorld;
import net.zhivchik.seedmap.engine.StructureHit;
import net.zhivchik.seedmap.engine.WorldManager;
import net.zhivchik.seedmap.map.MapState;
import net.zhivchik.seedmap.nav.IntegrityChecker;
import net.zhivchik.seedmap.nav.Navigator;
import net.zhivchik.seedmap.nav.RealmDetector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

public final class SeedMapGameTest implements FabricClientGameTest {
    private static final Logger LOG = LoggerFactory.getLogger("SeedMapTest");
    private static final String SEED = "1946031722";

    private final List<String> failures = new ArrayList<>();

    @Override
    public void runTest(ClientGameTestContext context) {
        context.getInput().resizeWindow(1600, 900);
        context.waitTicks(5);
        try (TestSingleplayerContext sp = context.worldBuilder()
                .setUseConsistentSettings(false)
                .adjustSettings(s -> s.setSeed(SEED))
                .create()) {
            sp.getClientLevel().waitForChunksRender();
            context.waitFor(mc -> {
                if (WorldManager.status() == WorldManager.Status.ERROR) throw new AssertionError("generator error: " + WorldManager.error());
                return WorldManager.status() == WorldManager.Status.READY;
            }, 1200);
            SeedWorld spWorld = context.computeOnClient(mc -> WorldManager.get());
            check(spWorld != null && spWorld.singleplayer, "SP generator must be ready");
            LOG.info("World seed {}", spWorld.seed);

            SeedWorld mpWorld;
            try {
                long t0 = System.currentTimeMillis();
                mpWorld = SeedWorld.vanilla("test|mp", spWorld.seed, "normal");
                LOG.info("Vanilla (multiplayer path) generator built in {} ms", System.currentTimeMillis() - t0);
            } catch (Exception e) {
                throw new AssertionError("vanilla generator failed", e);
            }

            if (!Boolean.getBoolean("seedmap.quick")) {
                compareBiomes(spWorld, mpWorld);
                sp.getServer().runOnServer(server -> verifyStructures(server, spWorld, mpWorld));
                sp.getServer().runOnServer(server -> verifyEndCityShips(server, spWorld, mpWorld));
            }
            mpWorld.close();

            uiScenario(context, sp, spWorld);
            integrityScenario(context, sp, spWorld);
            realmScenario(context, sp);
            firebaseScenario(context);
        }
        if (!failures.isEmpty()) {
            throw new AssertionError("SeedMap test failures:\n - " + String.join("\n - ", failures));
        }
        LOG.info("ALL SEEDMAP CHECKS PASSED");
    }

    private void check(boolean ok, String msg) {
        if (!ok) {
            failures.add(msg);
            LOG.error("FAIL: {}", msg);
        }
    }

    private void compareBiomes(SeedWorld a, SeedWorld b) {
        Random r = new Random(1);
        for (ResourceKey<Level> dim : SeedWorld.DIMENSIONS) {
            DimensionGen da = a.dim(dim), db = b.dim(dim);
            int diff = 0;
            for (int i = 0; i < 3000; i++) {
                int x = r.nextInt(40000) - 20000, z = r.nextInt(40000) - 20000, y = r.nextInt(300) - 60;
                String ba = key(da.biomeAt(x, y, z)), bb = key(db.biomeAt(x, y, z));
                if (!ba.equals(bb)) diff++;
            }
            LOG.info("Biomes {}: {} / 3000 differ between server and vanilla-path generator", dim.identifier(), diff);
            check(diff == 0, "biomes differ in " + dim.identifier() + ": " + diff);
        }
    }

    private static String key(Holder<Biome> h) {
        return h.unwrapKey().map(k -> k.identifier().toString()).orElse("?");
    }

    private void verifyStructures(MinecraftServer server, SeedWorld spWorld, SeedWorld mpWorld) {
        for (ResourceKey<Level> dim : SeedWorld.DIMENSIONS) {
            ServerLevel level = server.getLevel(dim);
            if (level == null) continue;
            DimensionGen ds = spWorld.dim(dim), dm = mpWorld.dim(dim);
            check(ds.sets.size() == dm.sets.size(), "structure set count differs in " + dim.identifier()
                    + ": server " + ds.sets.size() + " vs vanilla " + dm.sets.size());
            int[][] origins = dim.equals(Level.END)
                    ? new int[][]{{1500, 1500}, {-6000, 9000}, {20000, -14000}}
                    : new int[][]{{0, 0}, {12000, -9000}, {-20000, 15000}, {31000, 27000}, {-45000, -38000}};
            for (DimensionGen.SetInfo s : ds.sets) {
                DimensionGen.SetInfo m = null;
                for (DimensionGen.SetInfo k : dm.sets) if (k.setId().equals(s.setId())) m = k;
                check(m != null, "set " + s.setId() + " missing in vanilla path");
                if (m == null) continue;

                if (s.spread != null) {
                    int sp = Math.max(1, s.spread.spacing());
                    int radius = sp <= 2 ? 14 : 4;
                    int positives = 0, total = 0, mismatches = 0;
                    for (int[] o : origins) {
                        List<ChunkPos> candidates = new ArrayList<>();
                        int ocx = Math.floorDiv(o[0] >> 4, sp), ocz = Math.floorDiv(o[1] >> 4, sp);
                        for (int dx = -radius; dx <= radius; dx++) {
                            for (int dz = -radius; dz <= radius; dz++) {
                                candidates.add(s.spread.getPotentialStructureChunk(ds.state.getLevelSeed(), (ocx + dx) * sp, (ocz + dz) * sp));
                            }
                        }
                        int[] r = compareChunks(level, s, m, ds, dm, candidates);
                        total += candidates.size();
                        positives += r[0];
                        mismatches += r[1];
                        if (positives >= 3) break;
                    }
                    LOG.info("[{}] {}: {} candidate chunks checked, {} real structures, {} mismatches",
                            dim.identifier().getPath(), s.setId(), total, positives, mismatches);
                    continue;
                }

                List<ChunkPos> candidates = new ArrayList<>();
                if (s.rings != null) {
                    List<StructureHit> ringA = ds.ringHits(s).join(), ringB = dm.ringHits(m).join();
                    check(ringA.size() == ringB.size(), "ring count differs for " + s.setId() + ": " + ringA.size() + " vs " + ringB.size());
                    for (int i = 0; i < Math.min(ringA.size(), ringB.size()); i++) {
                        StructureHit ha = ringA.get(i), hb = ringB.get(i);
                        check(ha.x == hb.x && ha.y == hb.y && ha.z == hb.z, "ring hit " + i + " differs: " + ha.x + "," + ha.y + "," + ha.z + " vs " + hb.x + "," + hb.y + "," + hb.z);
                    }
                    for (int i = 0; i < Math.min(8, ringA.size()); i++) {
                        StructureHit h = ringA.get(i);
                        ChunkPos p = new ChunkPos(h.chunkX, h.chunkZ);
                        candidates.add(p);

                        StructureStart real = realStart(level, s.set, p);
                        int[] portal = portalOf(real);
                        check(portal != null, "server stronghold at " + p + " has no portal room");
                        if (portal != null) {
                            check(h.x == portal[0] && h.y == portal[1] && h.z == portal[2], "stronghold portal at " + p
                                    + ": mod=" + h.x + "," + h.y + "," + h.z + " server=" + portal[0] + "," + portal[1] + "," + portal[2]);
                        }
                    }
                    LOG.info("[{}] {}: {} strongholds, portal rooms of 8 nearest checked against server",
                            dim.identifier().getPath(), s.setId(), ringA.size());
                }
                int[] r = compareChunks(level, s, m, ds, dm, candidates);
                LOG.info("[{}] {}: {} candidate chunks checked, {} real structures, {} mismatches",
                        dim.identifier().getPath(), s.setId(), candidates.size(), r[0], r[1]);
            }
        }
    }

    private void verifyEndCityShips(MinecraftServer server, SeedWorld spWorld, SeedWorld mpWorld) {
        ServerLevel level = server.getLevel(Level.END);
        if (level == null) return;
        DimensionGen ds = spWorld.dim(Level.END), dm = mpWorld.dim(Level.END);
        DimensionGen.SetInfo s = ds.setsFor(StructureCategory.END_CITY).get(0);
        DimensionGen.SetInfo m = dm.setsFor(StructureCategory.END_CITY).get(0);
        int sp = s.spread.spacing();
        List<StructureHit> cities = new ArrayList<>();
        for (int[] o : new int[][]{{1500, 1500}, {-6000, 9000}, {20000, -14000}}) {
            int ocx = Math.floorDiv(o[0] >> 4, sp), ocz = Math.floorDiv(o[1] >> 4, sp);
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    ChunkPos p = s.spread.getPotentialStructureChunk(ds.state.getLevelSeed(), (ocx + dx) * sp, (ocz + dz) * sp);
                    ds.evaluate(s, p.x(), p.z()).ifPresent(cities::add);
                }
            }
        }
        List<java.util.concurrent.CompletableFuture<StructureHit.Details[]>> futures = new ArrayList<>();
        for (StructureHit h : cities) {
            StructureHit hm = dm.evaluate(m, h.chunkX, h.chunkZ).orElse(h);
            futures.add(net.zhivchik.seedmap.engine.Workers.submit(0,
                    () -> new StructureHit.Details[]{ds.buildDetails(h), dm.buildDetails(hm)}));
        }
        int withShip = 0, mismatches = 0;
        for (int i = 0; i < cities.size(); i++) {
            StructureHit h = cities.get(i);
            StructureHit.Details[] det = futures.get(i).join();
            StructureStart real = realStart(level, s.set, new ChunkPos(h.chunkX, h.chunkZ));
            boolean realShip = false;
            boolean targetInShip = false;
            if (real != null) {
                for (var piece : real.getPieces()) {
                    if (piece instanceof net.minecraft.world.level.levelgen.structure.TemplateStructurePiece tp
                            && "ship".equals(((net.zhivchik.seedmap.mixin.TemplateStructurePieceAccessor) tp).zhivchik$templateName())) {
                        realShip = true;
                        targetInShip = piece.getBoundingBox().isInside(new net.minecraft.core.BlockPos(h.x, h.y, h.z));
                    }
                }
            }
            if (realShip) withShip++;

            boolean categoryOk = (h.category == StructureCategory.END_CITY_SHIP) == realShip && (!realShip || targetInShip);
            boolean ok = det[0] != null && det[1] != null && det[0].endCityShip() == realShip && det[1].endCityShip() == realShip
                    && real != null && det[0].pieces() == real.getPieces().size() && categoryOk;
            if (!ok) {
                mismatches++;
                check(false, "end city " + h.x + "," + h.z + ": server ship=" + realShip + " sp=" + (det[0] == null ? "?" : det[0].endCityShip())
                        + " vanilla=" + (det[1] == null ? "?" : det[1].endCityShip()) + " pieces server=" + (real == null ? -1 : real.getPieces().size())
                        + " mod=" + (det[0] == null ? -1 : det[0].pieces()) + " category=" + h.category.id + " targetInShip=" + targetInShip);
            }
        }
        LOG.info("[the_end] end city ships: {} cities, {} with ship on server, {} mismatches", cities.size(), withShip, mismatches);
        check(cities.size() >= 10, "too few end cities sampled: " + cities.size());
        check(withShip > 0 && withShip < cities.size(), "sample must contain cities with and without ships");

        List<StructureHit> nearest = net.zhivchik.seedmap.engine.NearestSearch.find(ds, StructureCategory.END_CITY_SHIP,
                0, 0, 20000, 3, h -> true, () -> false);
        check(nearest.size() == 3, "expected 3 ship cities, got " + nearest.size());
        for (StructureHit h : nearest) {
            StructureStart real = realStart(level, s.set, new ChunkPos(h.chunkX, h.chunkZ));
            boolean ship = false;
            if (real != null) {
                for (var piece : real.getPieces()) {
                    if (piece instanceof net.minecraft.world.level.levelgen.structure.TemplateStructurePiece tp
                            && "ship".equals(((net.zhivchik.seedmap.mixin.TemplateStructurePieceAccessor) tp).zhivchik$templateName())) {
                        ship = true;
                    }
                }
            }
            check(ship, "nearest elytra city " + h.x + "," + h.z + " has no ship on server");
        }
        LOG.info("[the_end] nearest elytra cities from 0,0: {}", nearest.stream().map(h -> h.x + "," + h.y + "," + h.z).toList());
    }

    private int[] compareChunks(ServerLevel level, DimensionGen.SetInfo s, DimensionGen.SetInfo m,
                                DimensionGen ds, DimensionGen dm, List<ChunkPos> candidates) {
        int positives = 0, mismatches = 0;
        for (ChunkPos p : candidates) {
            String real = realStructure(level, s.set, p);
            Optional<StructureHit> a = ds.evaluate(s, p.x(), p.z());
            Optional<StructureHit> b = dm.evaluate(m, p.x(), p.z());
            String pa = a.map(h -> h.structureId).orElse(null), pb = b.map(h -> h.structureId).orElse(null);
            if (real != null) positives++;
            boolean ok = eq(real, pa) && eq(real, pb)
                    && (a.isEmpty() || b.isEmpty() || (a.get().x == b.get().x && a.get().y == b.get().y && a.get().z == b.get().z));
            if (!ok) {
                mismatches++;
                if (mismatches <= 5) {
                    check(false, s.setId() + " chunk " + p + ": real=" + real + " sp=" + pa + " vanilla=" + pb
                            + (a.isPresent() && b.isPresent() ? " posA=" + a.get().x + "," + a.get().y + "," + a.get().z + " posB=" + b.get().x + "," + b.get().y + "," + b.get().z : ""));
                }
            }
        }
        return new int[]{positives, mismatches};
    }

    private static StructureStart realStart(ServerLevel level, StructureSet set, ChunkPos p) {
        ChunkAccess chunk = level.getChunk(p.x(), p.z(), ChunkStatus.STRUCTURE_STARTS, true);
        for (StructureSet.StructureSelectionEntry e : set.structures()) {
            StructureStart st = chunk.getStartForStructure(e.structure().value());
            if (st != null && st.isValid()) return st;
        }
        return null;
    }

    private static int[] portalOf(StructureStart start) {
        if (start == null) return null;
        for (var piece : start.getPieces()) {
            if (piece.getType() == net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType.STRONGHOLD_PORTAL_ROOM) {
                var r = piece.getBoundingBox();
                return new int[]{(r.minX() + r.maxX()) / 2, r.minY() + 3, (r.minZ() + r.maxZ()) / 2};
            }
        }
        return null;
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static String realStructure(ServerLevel level, StructureSet set, ChunkPos p) {
        ChunkAccess chunk = level.getChunk(p.x(), p.z(), ChunkStatus.STRUCTURE_STARTS, true);
        for (StructureSet.StructureSelectionEntry e : set.structures()) {
            StructureStart st = chunk.getStartForStructure(e.structure().value());
            if (st != null && st.isValid()) {
                return e.structure().unwrapKey().map(k -> k.identifier().toString()).orElse("?");
            }
        }
        return null;
    }

    private void integrityScenario(ClientGameTestContext context, TestSingleplayerContext sp, SeedWorld world) {
        context.runOnClient(mc -> {
            ZhivchikSeedMap.config.integrityCheck = true;
            ZhivchikSeedMap.config.autoNext = true;
            ZhivchikSeedMap.config.arrivalRadius = 4;
            ZhivchikSeedMap.config.xaeroWaypoint = true;
            mc.setScreen(null);
        });

        context.runOnClient(mc -> Navigator.findAndSet(mc, world, Level.OVERWORLD, StructureCategory.RUINED_PORTAL,
                mc.player.getX(), mc.player.getZ(), false));
        context.waitFor(mc -> !Navigator.isSearching() && Navigator.target() != null
                && Navigator.target().category() == StructureCategory.RUINED_PORTAL, 1200);
        StructureHit portal = Navigator.target().hit();
        context.runOnClient(mc -> world.dim(Level.OVERWORLD).requestLoot(portal));
        context.waitFor(mc -> portal.loot != null, 1200);
        LOG.info("Ruined portal {} {} {}: {} containers, {} marker chests, {} solids", portal.x, portal.y, portal.z,
                portal.loot.containers().size(), portal.loot.markerChests().size(), portal.loot.solids().size());
        check(!portal.loot.containers().isEmpty(), "ruined portal must have a chest in its profile");
        sp.getServer().runCommand("tp @p " + (portal.x + 12) + " " + (portal.y + 6) + " " + portal.z);
        sp.getClientLevel().waitForChunksRender();
        context.waitFor(mc -> IntegrityChecker.state(world, Level.OVERWORLD, portal) != IntegrityChecker.State.UNKNOWN, 1200);
        IntegrityChecker.State before = IntegrityChecker.state(world, Level.OVERWORLD, portal);
        check(before == IntegrityChecker.State.INTACT, "fresh ruined portal must be intact, got " + before);
        if (net.zhivchik.seedmap.compat.XaeroWaypoints.available()) {
            check(net.zhivchik.seedmap.compat.XaeroWaypoints.hasWaypoint(), "Xaero waypoint must be placed on the target");
            LOG.info("Xaero waypoint placed: {}", net.zhivchik.seedmap.compat.XaeroWaypoints.hasWaypoint());
        }
        context.takeScreenshot("seedmap_integrity_portal_intact");
        for (net.minecraft.core.BlockPos c : portal.loot.containers()) {
            sp.getServer().runCommand("setblock " + c.getX() + " " + c.getY() + " " + c.getZ() + " air");
        }
        context.waitFor(mc -> IntegrityChecker.state(world, Level.OVERWORLD, portal).looted()
                && Navigator.target() != null && Navigator.target().hit() != portal && !Navigator.isSearching(), 1200);
        LOG.info("Looted portal detected, auto-next -> {} {}", Navigator.target().x(), Navigator.target().z());
        context.waitTicks(10);
        context.takeScreenshot("seedmap_integrity_portal_looted");

        context.runOnClient(mc -> mc.player.connection.sendCommand("seedmap find village"));
        context.waitFor(mc -> !Navigator.isSearching() && Navigator.target() != null
                && Navigator.target().category() == StructureCategory.VILLAGE, 1200);
        context.runOnClient(mc -> mc.player.connection.sendCommand("seedmap stop"));
        context.waitFor(mc -> Navigator.target() == null, 200);
        LOG.info("Commands /seedmap find + stop work");

        context.runOnClient(mc -> Navigator.findAndSet(mc, world, Level.END, StructureCategory.END_CITY_SHIP, 1500, 0, false));
        context.waitFor(mc -> !Navigator.isSearching() && Navigator.target() != null, 1200);
        StructureHit ship = Navigator.target().hit();
        context.runOnClient(mc -> world.dim(Level.END).requestLoot(ship));
        context.waitFor(mc -> ship.loot != null, 1200);
        check(!ship.loot.elytraFrames().isEmpty(), "elytra city must have an elytra frame in its profile");
        net.minecraft.core.BlockPos frame = ship.loot.elytraFrames().get(0);
        sp.getServer().runCommand("execute in minecraft:the_end run tp @p " + (frame.getX() + 10) + " " + (frame.getY() + 2) + " " + frame.getZ());
        context.waitTicks(5);

        context.runOnClient(mc -> {
            mc.player.getAbilities().flying = true;
            mc.player.onUpdateAbilities();
        });
        context.waitTicks(40);
        sp.getClientLevel().waitForChunksRender();
        try {
            context.waitFor(mc -> IntegrityChecker.state(world, Level.END, ship) != IntegrityChecker.State.UNKNOWN, 1200);
        } finally {
            LOG.info("Ship {} {} {} report: {}", ship.x, ship.y, ship.z, IntegrityChecker.lastReport);
        }
        check(IntegrityChecker.state(world, Level.END, ship) == IntegrityChecker.State.INTACT, "fresh elytra ship must be intact");
        context.takeScreenshot("seedmap_integrity_ship_intact");
        sp.getServer().runCommand("give @p minecraft:elytra");
        sp.getServer().runCommand("execute in minecraft:the_end run kill @e[type=item_frame,x=" + frame.getX() + ",y=" + frame.getY()
                + ",z=" + frame.getZ() + ",distance=..3]");
        context.waitFor(mc -> IntegrityChecker.state(world, Level.END, ship).looted(), 1200);
        check(IntegrityChecker.state(world, Level.END, ship) == IntegrityChecker.State.MINE,
                "elytra taken by the player must give MINE, got " + IntegrityChecker.state(world, Level.END, ship));
        check(net.zhivchik.seedmap.nav.LootAlerts.status(world, Level.END, ship) == net.zhivchik.seedmap.nav.LootAlerts.Status.MINE,
                "loot status must be MINE");
        LOG.info("Elytra taken by the player -> ship city marked MINE");
        context.waitTicks(10);
        context.takeScreenshot("seedmap_integrity_ship_looted");
        context.runOnClient(mc -> ZhivchikSeedMap.config.arrivalRadius = 24);
    }

    private void realmScenario(ClientGameTestContext context, TestSingleplayerContext sp) {
        RealmDetector.reset();
        RealmDetector.onCommand("an7");
        check("an7".equals(RealmDetector.detected()), "/an7 -> an7, got " + RealmDetector.detected());
        RealmDetector.onCommand("anarchy 12");
        check("an12".equals(RealmDetector.detected()), "/anarchy 12 -> an12, got " + RealmDetector.detected());
        RealmDetector.onGameMessage(net.minecraft.network.chat.Component.literal("Подключение к bw-lobby-3..."));
        check("an12".equals(RealmDetector.detected()), "lobby connect must not change realm, got " + RealmDetector.detected());
        RealmDetector.onGameMessage(net.minecraft.network.chat.Component.literal("Подключение к anarchy-205..."));
        check("an205".equals(RealmDetector.detected()), "proxy message -> an205, got " + RealmDetector.detected());
        check("an3".equals(RealmDetector.normalize("Анархия #3")) && "an3".equals(RealmDetector.normalize("AN-03")),
                "normalize must unify anarchy names");

        sp.getServer().runCommand("scoreboard objectives add zsm dummy \"§6§lАнархия #42\"");
        sp.getServer().runCommand("scoreboard objectives setdisplay sidebar zsm");
        sp.getServer().runCommand("scoreboard players set Онлайн: zsm 205");
        context.waitTicks(10);
        context.runOnClient(RealmDetector::scan);
        check("an42".equals(RealmDetector.detected()), "sidebar 'Анархия #42' -> an42, got " + RealmDetector.detected());
        sp.getServer().runCommand("scoreboard objectives remove zsm");

        String k1 = net.zhivchik.seedmap.engine.WorldManager.mpKey("mc.masedworld.net", "an1", 123L, "normal");
        String k2 = net.zhivchik.seedmap.engine.WorldManager.mpKey("mc.masedworld.net", "an2", 123L, "normal");
        String k0 = net.zhivchik.seedmap.engine.WorldManager.mpKey("mc.masedworld.net", "", 123L, "normal");
        check(!k1.equals(k2) && k0.equals("mp|mc.masedworld.net|123|normal"), "realm keys: " + k0 + " / " + k1 + " / " + k2);
        RealmDetector.reset();
        LOG.info("Realm detection OK: {} | {} | {}", k0, k1, k2);
    }

    private void firebaseScenario(ClientGameTestContext context) {
        String url = ZhivchikSeedMap.config.syncUrl;
        if (!net.zhivchik.seedmap.nav.FirebaseSync.isFirebase(url)) {
            LOG.info("Firebase scenario skipped: sync url is not Firebase");
            return;
        }

        String rules = net.zhivchik.seedmap.nav.FirebaseSync.rulesJson(net.zhivchik.seedmap.SeedMapConfig.FIREBASE_OPEN_NODES);
        com.google.gson.JsonObject rj = com.google.gson.JsonParser.parseString(rules).getAsJsonObject().getAsJsonObject("rules");
        String key = net.zhivchik.seedmap.nav.FirebaseSync.pathKey();
        check(key.startsWith("k") && rules.contains("$key === '" + key + "'") && rj.has("seedmap")
                && net.zhivchik.seedmap.nav.FirebaseSync.dataPath().equals("/seedmap/" + key + "/v1"), "rules must lock seedmap by key: " + rules);
        for (String n : net.zhivchik.seedmap.SeedMapConfig.FIREBASE_OPEN_NODES) check(rj.has(n), "rules must keep " + n + " open");
        LOG.info("Firebase rules OK, data path {}", net.zhivchik.seedmap.nav.FirebaseSync.dataPath());
        String run = Long.toHexString(System.nanoTime());
        String idA = "test-" + run + "@an1|123|normal";
        String idB = "test-" + run + "@an2|123|normal";
        java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
        try {
            String legacyNode = url + "/seedmap/v1/" + net.zhivchik.seedmap.nav.FirebaseSync.nodeFor(idA);
            com.google.gson.JsonObject old = new com.google.gson.JsonObject();
            com.google.gson.JsonObject oldPayload = new com.google.gson.JsonObject();
            oldPayload.addProperty("d", "minecraft:the_nether");
            oldPayload.addProperty("x", 77);
            oldPayload.addProperty("z", -88);
            oldPayload.addProperty("b", "OldTester");
            oldPayload.addProperty("c", "fortress");
            old.addProperty("legacyentry0001/v", net.zhivchik.seedmap.nav.FirebaseSync.encrypt(idA, oldPayload));
            http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(legacyNode + ".json"))
                    .method("PATCH", java.net.http.HttpRequest.BodyPublishers.ofString(old.toString())).build(),
                    java.net.http.HttpResponse.BodyHandlers.discarding());
            net.zhivchik.seedmap.nav.FirebaseSync.push(idA, "minecraft:the_end", 1628, 162, "Tester", "end_city_ship");
            net.zhivchik.seedmap.nav.FirebaseSync.push(idA, "minecraft:overworld", -4321, 9876, "Tester", "looted:village");
            context.waitTicks(40);

            context.waitFor(mc -> {
                net.zhivchik.seedmap.nav.FirebaseSync.ensureStream(idA);
                return net.zhivchik.seedmap.nav.SharedVisited.countFor(idA) >= 3;
            }, 1200);
            check(net.zhivchik.seedmap.nav.SharedVisited.isLootedKey(idA, "minecraft:overworld|-4321|9876"), "looted mark must arrive");
            LOG.info("Legacy (2.4.0) mark migrated to the keyed path: {}", net.zhivchik.seedmap.nav.SharedVisited.countFor(idA) >= 3);
            check(!net.zhivchik.seedmap.nav.SharedVisited.isLootedKey(idA, "minecraft:the_end|1628|162"), "visited-only mark must not be looted");

            net.zhivchik.seedmap.nav.FirebaseSync.push(idA, "minecraft:overworld", -4321, 9876, "Other", "village");
            for (int i = 0; i < 40; i++) {
                context.waitTick();
                context.runOnClient(mc -> net.zhivchik.seedmap.nav.FirebaseSync.ensureStream(idA));
            }
            check(net.zhivchik.seedmap.nav.SharedVisited.isLootedKey(idA, "minecraft:overworld|-4321|9876"), "looted must survive a later visit");

            String nodeA = net.zhivchik.seedmap.nav.FirebaseSync.nodeFor(idA);
            String raw = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url + net.zhivchik.seedmap.nav.FirebaseSync.dataPath() + "/" + nodeA + ".json")).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString()).body();
            check(!raw.contains("1628") && !raw.contains("4321") && !raw.contains("the_end") && !raw.contains("Tester") && !raw.contains("test-"),
                    "database must contain no plaintext: " + raw);
            LOG.info("Firebase raw node ({} bytes): {}", raw.length(), raw.length() > 160 ? raw.substring(0, 160) + "…" : raw);

            for (int i = 0; i < 60; i++) {
                context.waitTick();
                context.runOnClient(mc -> net.zhivchik.seedmap.nav.FirebaseSync.ensureStream(idB));
            }
            check(net.zhivchik.seedmap.nav.SharedVisited.countFor(idB) == 0, "other anarchy must not see marks");
            check(!nodeA.equals(net.zhivchik.seedmap.nav.FirebaseSync.nodeFor(idB)), "realms must use different nodes");
            LOG.info("Firebase sync OK: {} marks, encrypted, realms isolated", net.zhivchik.seedmap.nav.SharedVisited.countFor(idA));
        } catch (Exception e) {
            check(false, "firebase scenario failed: " + e);
        } finally {
            try {
                String rawA = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url + net.zhivchik.seedmap.nav.FirebaseSync.dataPath() + "/"
                        + net.zhivchik.seedmap.nav.FirebaseSync.nodeFor(idA) + ".json")).build(), java.net.http.HttpResponse.BodyHandlers.ofString()).body();
                LOG.info("Firebase diag: status='{}' countA={} rawA={}", net.zhivchik.seedmap.nav.SharedVisited.status(),
                        net.zhivchik.seedmap.nav.SharedVisited.countFor(idA), rawA.length() > 300 ? rawA.substring(0, 300) : rawA);
            } catch (Exception ignored) {
            }
            net.zhivchik.seedmap.nav.FirebaseSync.stop();
            try {
                http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url + "/seedmap/v1/"
                        + net.zhivchik.seedmap.nav.FirebaseSync.nodeFor(idA) + ".json")).DELETE().build(),
                        java.net.http.HttpResponse.BodyHandlers.discarding());
            } catch (Exception ignored) {
            }
            for (String id : new String[]{idA, idB}) {
                try {
                    http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url + net.zhivchik.seedmap.nav.FirebaseSync.dataPath() + "/"
                                    + net.zhivchik.seedmap.nav.FirebaseSync.nodeFor(id) + ".json")).DELETE().build(),
                            java.net.http.HttpResponse.BodyHandlers.discarding());
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void uiScenario(ClientGameTestContext context, TestSingleplayerContext sp, SeedWorld world) {
        sp.getServer().runCommand("gamemode creative @a");
        sp.getServer().runCommand("time set day");
        context.waitTicks(10);

        context.runOnClient(mc -> {
            ZhivchikSeedMap.config.autoNext = true;
            Navigator.findAndSet(mc, world, Level.OVERWORLD, StructureCategory.VILLAGE, mc.player.getX(), mc.player.getZ(), false);
        });
        context.waitFor(mc -> Navigator.target() != null && !Navigator.isSearching(), 1200);
        Navigator.Target first = Navigator.target();
        LOG.info("First village target: {} {} {}", first.x(), first.y(), first.z());
        sp.getServer().runOnServer(server -> {
            ServerLevel lvl = server.overworld();
            String real = realStructure(lvl, first.hit().structure.unwrapKey().isPresent()
                    ? setOf(world, first.hit()) : null, new ChunkPos(first.hit().chunkX, first.hit().chunkZ));
            check(real != null && real.startsWith("minecraft:village"), "navigation target must be a real village, got " + real);
        });

        context.runOnClient(mc -> mc.setScreen(null));
        context.waitTicks(5);
        context.takeScreenshot("seedmap_hud_target");

        sp.getServer().runCommand("tp @p " + first.x() + " 200 " + first.z());
        context.waitFor(mc -> {
            Navigator.Target t = Navigator.target();
            return t != null && !Navigator.isSearching() && (t.x() != first.x() || t.z() != first.z());
        }, 1200);
        Navigator.Target second = Navigator.target();
        check(second != null && (second.x() != first.x() || second.z() != first.z()), "auto-next must pick a new target");
        boolean visited = context.computeOnClient(mc -> ZhivchikSeedMap.config.visited.contains(
                Navigator.visitedKey(world.key, Level.OVERWORLD, first.x(), first.z())));
        check(visited, "arrived village must be marked visited");
        LOG.info("Auto-next target: {} {} {}", second.x(), second.y(), second.z());
        context.waitTicks(20);
        context.takeScreenshot("seedmap_hud_auto_next");

        int px = first.x();
        net.zhivchik.seedmap.SeedMapConfig.Barrier barrier = second.x() > px
                ? new net.zhivchik.seedmap.SeedMapConfig.Barrier(-30000, -30000, px + 50, 30000)
                : new net.zhivchik.seedmap.SeedMapConfig.Barrier(px - 50, -30000, 30000, 30000);
        context.runOnClient(mc -> {
            net.zhivchik.seedmap.nav.Barriers.set(world, Level.OVERWORLD, barrier);
            Navigator.findAndSet(mc, world, Level.OVERWORLD, StructureCategory.VILLAGE, mc.player.getX(), mc.player.getZ(), false);
        });
        context.waitFor(mc -> !Navigator.isSearching() && Navigator.target() != null
                && (Navigator.target().x() != second.x() || Navigator.target().z() != second.z()), 1200);
        Navigator.Target fenced = Navigator.target();
        check(fenced != null && barrier.contains(fenced.x(), fenced.z()), "target must be inside the barrier, got "
                + (fenced == null ? "none" : fenced.x() + "," + fenced.z()));
        LOG.info("Barrier target: {} {} (barrier X {}..{})", fenced.x(), fenced.z(), barrier.minX, barrier.maxX);

        context.setScreen(() -> new net.zhivchik.seedmap.gui.HudEditScreen(null));
        context.waitTicks(10);
        context.takeScreenshot("seedmap_hud_edit");
        context.setScreen(() -> new net.zhivchik.seedmap.gui.BarrierScreen(null, world, Level.OVERWORLD));
        context.waitTicks(10);
        context.takeScreenshot("seedmap_barrier_screen");
        context.setScreen(() -> new net.zhivchik.seedmap.gui.SyncScreen(null));
        context.waitTicks(10);
        context.takeScreenshot("seedmap_sync_screen");
        context.setScreen(() -> new net.zhivchik.seedmap.gui.SyncGuideScreen(null));
        context.waitTicks(10);
        context.takeScreenshot("seedmap_sync_guide");
        context.runOnClient(mc -> mc.setScreen(null));

        context.runOnClient(mc -> {
            MapState.viewDim = Level.OVERWORLD;
            MapState.centerX = px;
            MapState.centerZ = first.z();
            MapState.scale = 1.0 / 8;
            ZhivchikSeedMap.config.sidebarTab = "world";
        });
        context.setScreen(SeedMapScreen::new);
        waitMapIdle(context);
        context.takeScreenshot("seedmap_map_barrier");
        context.runOnClient(mc -> net.zhivchik.seedmap.nav.Barriers.set(world, Level.OVERWORLD, null));

        context.runOnClient(mc -> {
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
            ZhivchikSeedMap.config.hiddenCategories = new java.util.HashSet<>();
            MapState.scale = 1.0 / 160;
            ZhivchikSeedMap.config.sidebarTab = "structures";
        });
        context.setScreen(SeedMapScreen::new);
        waitMapIdle(context);
        context.waitTicks(60);
        LOG.info("Map frame build time at 1px=160 blocks: {} ms ({} markers)", String.format("%.2f", SeedMapScreen.avgFrameMs), markerCount(context));
        context.takeScreenshot("seedmap_map_far");
        context.runOnClient(mc -> MapState.scale = 1.0 / 32);
        waitMapIdle(context);
        context.waitTicks(60);
        LOG.info("Map frame build time at 1px=32 blocks: {} ms ({} markers)", String.format("%.2f", SeedMapScreen.avgFrameMs), markerCount(context));
        context.takeScreenshot("seedmap_map_mid");
        context.runOnClient(mc -> MapState.scale = 1.0 / 12);
        waitMapIdle(context);
        context.waitTicks(60);
        LOG.info("Map frame build time at 1px=12 blocks: {} ms ({} markers)", String.format("%.2f", SeedMapScreen.avgFrameMs), markerCount(context));
        context.runOnClient(mc -> mc.setScreen(null));

        context.runOnClient(mc -> {
            MapState.viewDim = Level.OVERWORLD;
            MapState.centerX = mc.player.getX();
            MapState.centerZ = mc.player.getZ();
            MapState.scale = 0.25;
            ZhivchikSeedMap.config.sidebarTab = "structures";
        });
        context.setScreen(SeedMapScreen::new);
        waitMapIdle(context);
        context.takeScreenshot("seedmap_map_default");

        context.runOnClient(mc -> MapState.scale = 1.0 / 24);
        waitMapIdle(context);
        context.takeScreenshot("seedmap_map_zoomed_out");

        context.runOnClient(mc -> {
            MapState.scale = 1.0;
            ZhivchikSeedMap.config.sidebarTab = "target";
        });
        context.setScreen(SeedMapScreen::new);
        waitMapIdle(context);
        context.takeScreenshot("seedmap_map_zoomed_in_target_tab");

        context.runOnClient(mc -> {
            MapState.viewDim = Level.NETHER;
            MapState.centerX = 0;
            MapState.centerZ = 0;
            MapState.scale = 1.0 / 6;
            ZhivchikSeedMap.config.sidebarTab = "world";
        });
        context.setScreen(SeedMapScreen::new);
        waitMapIdle(context);
        context.takeScreenshot("seedmap_map_nether_world_tab");

        context.runOnClient(mc -> {
            MapState.viewDim = Level.END;
            MapState.centerX = 0;
            MapState.centerZ = 0;
            MapState.scale = 1.0 / 16;
            ZhivchikSeedMap.config.sidebarTab = "structures";
        });
        context.setScreen(SeedMapScreen::new);
        waitMapIdle(context);
        context.takeScreenshot("seedmap_map_end");
        context.runOnClient(mc -> mc.setScreen(null));
    }

    private static int markerCount(ClientGameTestContext context) {
        return context.computeOnClient(mc -> mc.screen instanceof SeedMapScreen g ? g.visibleMarkerCount() : -1);
    }

    private static StructureSet setOf(SeedWorld world, StructureHit hit) {
        return world.dim(Level.OVERWORLD).sets.get(hit.setIndex).set;
    }

    private static void waitMapIdle(ClientGameTestContext context) {
        context.waitTicks(20);
        long t0 = System.currentTimeMillis();
        while (net.zhivchik.seedmap.engine.Workers.pending() > 0 && System.currentTimeMillis() - t0 < 60000) {
            context.waitTicks(10);
        }
        context.waitTicks(30);
    }
}
