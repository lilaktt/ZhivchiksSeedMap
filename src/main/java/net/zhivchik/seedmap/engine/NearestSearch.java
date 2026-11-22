package net.zhivchik.seedmap.engine;

import net.minecraft.world.level.ChunkPos;
import net.zhivchik.seedmap.catalog.StructureCategory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

public final class NearestSearch {
    private NearestSearch() {}

    public static List<StructureHit> find(DimensionGen d, StructureCategory category, double ox, double oz,
                                          int maxBlocks, int want, Predicate<StructureHit> accept, BooleanSupplier cancelled) {
        List<StructureHit> found = new ArrayList<>();
        double maxSqr = (double) maxBlocks * maxBlocks;
        Comparator<StructureHit> byDist = Comparator.comparingDouble(h -> h.distSqr(ox, oz));

        for (DimensionGen.SetInfo s : d.setsFor(category)) {
            if (cancelled.getAsBoolean()) break;
            if (s.rings != null) {
                for (StructureHit h : d.ringHits(s).join()) {
                    if (h.category == category && h.distSqr(ox, oz) <= maxSqr && accept.test(h)) found.add(h);
                }
                continue;
            }
            if (s.spread == null) continue;

            int sp = Math.max(1, s.spread.spacing());
            long seed = d.state.getLevelSeed();
            int originCellX = Math.floorDiv(((int) Math.floor(ox)) >> 4, sp);
            int originCellZ = Math.floorDiv(((int) Math.floor(oz)) >> 4, sp);
            int cellBlocks = sp * 16;
            int maxR = maxBlocks / cellBlocks + 2;
            List<StructureHit> local = new ArrayList<>();

            for (int r = 0; r <= maxR && !cancelled.getAsBoolean(); r++) {
                if (local.size() >= want) {
                    local.sort(byDist);
                    double kth = Math.sqrt(local.get(want - 1).distSqr(ox, oz));

                    if ((double) (r - 1) * cellBlocks > kth) break;
                }
                List<CompletableFuture<Optional<StructureHit>>> ring = new ArrayList<>();
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        ChunkPos p = s.spread.getPotentialStructureChunk(seed, (originCellX + dx) * sp, (originCellZ + dz) * sp);
                        double cx = p.getMiddleBlockX() - ox, cz = p.getMiddleBlockZ() - oz;
                        if (cx * cx + cz * cz > maxSqr + 2.0 * cellBlocks * cellBlocks) continue;
                        ring.add(Workers.submit(Workers.PRIORITY_SEARCH + r, () -> d.evaluate(s, p.x(), p.z())));
                    }
                }
                for (CompletableFuture<Optional<StructureHit>> f : ring) {
                    Optional<StructureHit> h = f.join();
                    if (h.isPresent() && h.get().category == category && h.get().distSqr(ox, oz) <= maxSqr && accept.test(h.get())) {
                        local.add(h.get());
                    }
                }
            }
            found.addAll(local);
        }
        found.sort(byDist);
        return found.size() > want ? new ArrayList<>(found.subList(0, want)) : found;
    }
}
