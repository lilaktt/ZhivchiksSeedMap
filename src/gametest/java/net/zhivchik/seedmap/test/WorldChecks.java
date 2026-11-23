package net.zhivchik.seedmap.test;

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

final class WorldChecks {
    private static final Logger LOG = LoggerFactory.getLogger("SeedMapTest");
    private final List<String> failures;

    WorldChecks(List<String> failures) {
        this.failures = failures;
    }

    private void check(boolean ok, String msg) {
        if (!ok) {
            failures.add(msg);
            LOG.error("FAIL: {}", msg);
        }
    }

    void compareBiomes(SeedWorld a, SeedWorld b) {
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

    void verifyStructures(MinecraftServer server, SeedWorld spWorld, SeedWorld mpWorld) {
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

    void verifyEndCityShips(MinecraftServer server, SeedWorld spWorld, SeedWorld mpWorld) {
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

    static String realStructure(ServerLevel level, StructureSet set, ChunkPos p) {
        ChunkAccess chunk = level.getChunk(p.x(), p.z(), ChunkStatus.STRUCTURE_STARTS, true);
        for (StructureSet.StructureSelectionEntry e : set.structures()) {
            StructureStart st = chunk.getStartForStructure(e.structure().value());
            if (st != null && st.isValid()) {
                return e.structure().unwrapKey().map(k -> k.identifier().toString()).orElse("?");
            }
        }
        return null;
    }
}
