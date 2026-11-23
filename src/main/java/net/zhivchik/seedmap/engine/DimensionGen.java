package net.zhivchik.seedmap.engine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
//#if MC >= 26.3
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
//#endif
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.zhivchik.seedmap.catalog.StructureCategory;
import net.zhivchik.seedmap.mixin.StructurePlacementAccessor;
import net.zhivchik.seedmap.mixin.TemplateStructurePieceAccessor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

public final class DimensionGen {
    public final SeedWorld world;
    public final ResourceKey<Level> level;
    public final ChunkGenerator generator;
    public final BiomeSource biomeSource;
    public final RandomState randomState;
    private final Climate.Sampler climate;
//#if MC >= 26.3
    private final net.minecraft.world.level.biome.BiomeResolver resolver;
//#endif
    public final ChunkGeneratorStructureState state;
    public final LevelHeightAccessor heightAccessor;
    public final List<SetInfo> sets;

    DimensionGen(SeedWorld world, ResourceKey<Level> level, ChunkGenerator generator, RandomState randomState,
                 ChunkGeneratorStructureState state, LevelHeightAccessor heightAccessor) {
        this.world = world;
        this.level = level;
        this.generator = generator;
        this.biomeSource = generator.getBiomeSource();
        this.randomState = randomState;
//#if MC >= 26.3
        this.climate = randomState.createClimateSampler(SamplerContext.EMPTY_UNCACHED);
        this.resolver = biomeSource.createUncachedResolver(randomState);
//#else
        this.climate = randomState.sampler();
//#endif
        this.state = state;
        this.heightAccessor = heightAccessor;
        List<SetInfo> list = new ArrayList<>();
        for (Holder<StructureSet> h : state.possibleStructureSets()) {
            list.add(new SetInfo(list.size(), h));
        }
        this.sets = Collections.unmodifiableList(list);
    }

    public Holder<Biome> biomeAt(int blockX, int blockY, int blockZ) {
        return biomeAtQuart(QuartPos.fromBlock(blockX), QuartPos.fromBlock(blockY), QuartPos.fromBlock(blockZ));
    }

    public Holder<Biome> biomeAtQuart(int qx, int qy, int qz) {
//#if MC >= 26.3
        return resolver.getNoiseBiome(qx, qy, qz);
//#else
        return biomeSource.getNoiseBiome(qx, qy, qz, climate);
//#endif
    }

    public final class SetInfo {
        public final int index;
        public final Holder<StructureSet> holder;
        public final StructureSet set;
        public final StructurePlacement placement;
        public final RandomSpreadStructurePlacement spread;
        public final ConcentricRingsStructurePlacement rings;
        public final Set<StructureCategory> categories;
        public final int regionChunks;

        final ConcurrentHashMap<Long, Optional<StructureHit>> chunkCache = new ConcurrentHashMap<>();
        final ConcurrentHashMap<Long, Region> regions = new ConcurrentHashMap<>();
        volatile CompletableFuture<List<StructureHit>> ringHits;

        SetInfo(int index, Holder<StructureSet> holder) {
            this.index = index;
            this.holder = holder;
            this.set = holder.value();
            this.placement = set.placement();
            this.spread = placement instanceof RandomSpreadStructurePlacement r ? r : null;
            this.rings = placement instanceof ConcentricRingsStructurePlacement c ? c : null;
            Set<StructureCategory> cats = new LinkedHashSet<>();
            for (StructureSet.StructureSelectionEntry e : set.structures()) {
                String sid = idOf(e.structure());
                if (sid.equals("minecraft:end_city")) {
                    cats.add(StructureCategory.END_CITY_SHIP);
                    cats.add(StructureCategory.END_CITY);
                } else {
                    cats.add(StructureCategory.forStructure(sid));
                }
            }
            this.categories = Collections.unmodifiableSet(cats);
            int sp = spread != null ? Math.max(1, spread.spacing()) : 32;
            this.regionChunks = Math.max(16, Math.min(128, Integer.highestOneBit(sp) * 2));
        }

        public boolean produces(StructureCategory c) {
            return categories.contains(c);
        }

        public double densityPerChunk() {
            if (spread == null) return 0;
            double sp = Math.max(1, spread.spacing());
            return placementFrequency() / (sp * sp);
        }

        private double placementFrequency() {
//#if MC >= 26.3
            if (!(placement instanceof net.minecraft.world.level.levelgen.structure.placement.AbstractSpreadingStructurePlacement)) return 1.0;
//#endif
            return ((StructurePlacementAccessor) placement).zhivchik$frequency();
        }

        public String setId() {
            return holder.unwrapKey().map(k -> k.identifier().toString()).orElse("set#" + index);
        }
    }

    static String idOf(Holder<Structure> h) {
        return h.unwrapKey().map(k -> k.identifier().toString()).orElse("unknown:structure");
    }

    public Optional<StructureHit> evaluate(SetInfo s, int cx, int cz) {
        long key = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
        Optional<StructureHit> cached = s.chunkCache.get(key);
        if (cached != null) return cached;
        if (!s.placement.isStructureChunk(state, cx, cz)) {
            return Optional.empty();
        }
        Optional<StructureHit> result;
        try {
            result = evaluateUncached(s, cx, cz);
        } catch (RetryLater e) {
            INCOMPLETE.set(true);
            return Optional.empty();
        }
        Optional<StructureHit> prev = s.chunkCache.putIfAbsent(key, result);
        return prev != null ? prev : result;
    }

    private Optional<StructureHit> evaluateUncached(SetInfo s, int cx, int cz) {
        List<StructureSet.StructureSelectionEntry> structures = s.set.structures();
        ChunkPos chunkPos = new ChunkPos(cx, cz);
        if (structures.isEmpty()) return Optional.empty();
        if (structures.size() == 1) {
            return tryGenerate(s, structures.get(0), chunkPos);
        }
        ArrayList<StructureSet.StructureSelectionEntry> options = new ArrayList<>(structures);
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureSeed(state.getLevelSeed(), cx, cz);
        int total = 0;
        for (StructureSet.StructureSelectionEntry option : options) {
            total += option.weight();
        }
        while (!options.isEmpty()) {
            int choice = random.nextInt(total);
            int index = 0;
            for (StructureSet.StructureSelectionEntry option : options) {
                choice -= option.weight();
                if (choice < 0) break;
                index++;
            }
            StructureSet.StructureSelectionEntry selected = options.get(index);
            Optional<StructureHit> hit = tryGenerate(s, selected, chunkPos);
            if (hit.isPresent()) return hit;
            options.remove(index);
            total -= selected.weight();
        }
        return Optional.empty();
    }

    private Structure.GenerationContext context(Structure structure, ChunkPos chunkPos) {
        HolderSet<Biome> biomes = structure.biomes();
        Predicate<Holder<Biome>> biomePredicate = biomes::contains;
//#if MC >= 26.3
        return new Structure.GenerationContext(world.registries, generator, biomeSource, climate, randomState,
                world.templates, state.getLevelSeed(), chunkPos, heightAccessor, biomePredicate);
//#else
        return new Structure.GenerationContext(world.registries, generator, biomeSource, randomState,
                world.templates, state.getLevelSeed(), chunkPos, heightAccessor, biomePredicate);
//#endif
    }

    private StructureStart generateStart(Holder<Structure> holder, ChunkPos chunkPos, Predicate<Holder<Biome>> biomes) {
//#if MC >= 26.3
        return holder.value().generate(holder, level, world.registries, generator, biomeSource, climate, randomState,
                world.templates, state.getLevelSeed(), chunkPos, 0, heightAccessor, biomes);
//#elseif MC >= 1.21.2
        return holder.value().generate(holder, level, world.registries, generator, biomeSource, randomState,
                world.templates, state.getLevelSeed(), chunkPos, 0, heightAccessor, biomes);
//#else
        return holder.value().generate(world.registries, generator, biomeSource, randomState,
                world.templates, state.getLevelSeed(), chunkPos, 0, heightAccessor, biomes);
//#endif
    }

    private Optional<StructureHit> tryGenerate(SetInfo s, StructureSet.StructureSelectionEntry selected, ChunkPos chunkPos) {
        Holder<Structure> holder = selected.structure();
        Structure structure = holder.value();
        Optional<Structure.GenerationStub> stub = Optional.empty();
        for (int attempt = 0; ; attempt++) {
            try {
                stub = structure.findValidGenerationPoint(context(structure, chunkPos));
                break;
            } catch (java.util.ConcurrentModificationException e) {
                if (attempt >= 4) {
                    SeedMapLog.LOGGER.warn("Template cache race for {} in chunk {}, will retry later", idOf(holder), chunkPos);
                    throw new RetryLater();
                }
                try {
                    Thread.sleep(5L << attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new RetryLater();
                }
            } catch (Throwable t) {
                SeedMapLog.error("Failed to check " + idOf(holder) + " in chunk " + chunkPos, t);
                return Optional.empty();
            }
        }
        if (stub.isEmpty()) return Optional.empty();
        String id = idOf(holder);
        StructureCategory cat = StructureCategory.forStructure(id);
        var pos = stub.get().position();
        StructureHit hit = new StructureHit(id, cat, holder, s.index, chunkPos.x(), chunkPos.z(), pos.getX(), pos.getY(), pos.getZ());
        if (cat == StructureCategory.STRONGHOLD) {
            StructureHit.Details d = buildDetails(hit);
            if (d != null && d.hasPortal()) {
                StructureHit moved = new StructureHit(id, cat, holder, s.index, chunkPos.x(), chunkPos.z(),
                        d.portalX(), d.portalY(), d.portalZ(), pos.getX(), pos.getY(), pos.getZ());
                moved.details = d;
                return Optional.of(moved);
            }
            hit.details = d;
        }
        if (id.equals("minecraft:end_city")) {
            StructureHit.Details d = buildEndCityDetails(hit);
            if (d != null && d.endCityShip()) {
                StructureHit moved = new StructureHit(id, StructureCategory.END_CITY_SHIP, holder, s.index, chunkPos.x(), chunkPos.z(),
                        d.shipX(), d.shipY(), d.shipZ(), pos.getX(), pos.getY(), pos.getZ());
                moved.details = d;
                return Optional.of(moved);
            }
            hit.details = d;
        }
        return Optional.of(hit);
    }

    private static final Object STRONGHOLD_LOCK = new Object();

    public StructureHit.Details buildDetails(StructureHit hit) {
        if (hit.structureId.equals("minecraft:end_city")) {
            return buildEndCityDetails(hit);
        }
        if (hit.category == StructureCategory.STRONGHOLD) {
            synchronized (STRONGHOLD_LOCK) {
                return buildDetailsUnlocked(hit);
            }
        }
        return buildDetailsUnlocked(hit);
    }

    private StructureHit.Details buildDetailsUnlocked(StructureHit hit) {
        try {
            Structure structure = hit.structure.value();
            ChunkPos chunkPos = new ChunkPos(hit.chunkX, hit.chunkZ);
            HolderSet<Biome> biomes = structure.biomes();
            StructureStart start = generateStart(hit.structure, chunkPos, biomes::contains);
            if (!start.isValid()) return null;
            BoundingBox bb = start.getBoundingBox();
            boolean ship = false, zombie = false;
            int px = 0, py = Integer.MIN_VALUE, pz = 0;
            for (StructurePiece piece : start.getPieces()) {
                if (piece.getType() == StructurePieceType.STRONGHOLD_PORTAL_ROOM) {
                    BoundingBox r = piece.getBoundingBox();
                    px = (r.minX() + r.maxX()) / 2;
                    py = r.minY() + 3;
                    pz = (r.minZ() + r.maxZ()) / 2;
                }
                if (piece instanceof TemplateStructurePiece tp && piece.getType() == StructurePieceType.END_CITY_PIECE) {
                    String name = ((TemplateStructurePieceAccessor) tp).zhivchik$templateName();
                    if (name != null && name.contains("ship")) ship = true;
                }
                if (piece instanceof PoolElementStructurePiece pe && pe.getElement().toString().contains("zombie")) {
                    zombie = true;
                }
            }
            return new StructureHit.Details(bb.minX(), bb.minY(), bb.minZ(), bb.maxX(), bb.maxY(), bb.maxZ(),
                    start.getPieces().size(), ship, zombie, px, py, pz, 0, Integer.MIN_VALUE, 0);
        } catch (Throwable t) {
            SeedMapLog.error("Failed to build " + hit.structureId, t);
            return null;
        }
    }

    private StructureHit.Details buildEndCityDetails(StructureHit hit) {
        try {
            Structure structure = hit.structure.value();
            Structure.GenerationContext ctx = context(structure, new ChunkPos(hit.chunkX, hit.chunkZ));
            Rotation rotation = Rotation.getRandom(ctx.random());
            List<StructurePiece> pieces = EndCityReplica.build(world.templates, new BlockPos(hit.startX, hit.startY, hit.startZ), rotation, ctx.random());
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            boolean ship = false;
            int sx = 0, sy = Integer.MIN_VALUE, sz = 0;
            for (StructurePiece p : pieces) {
                BoundingBox b = p.getBoundingBox();
                minX = Math.min(minX, b.minX());
                minY = Math.min(minY, b.minY());
                minZ = Math.min(minZ, b.minZ());
                maxX = Math.max(maxX, b.maxX());
                maxY = Math.max(maxY, b.maxY());
                maxZ = Math.max(maxZ, b.maxZ());
                if (p instanceof TemplateStructurePiece tp && "ship".equals(((TemplateStructurePieceAccessor) tp).zhivchik$templateName())) {
                    ship = true;
                    sx = (b.minX() + b.maxX()) / 2;
                    sy = (b.minY() + b.maxY()) / 2;
                    sz = (b.minZ() + b.maxZ()) / 2;
                }
            }
            return new StructureHit.Details(minX, minY, minZ, maxX, maxY, maxZ, pieces.size(), ship, false,
                    0, Integer.MIN_VALUE, 0, sx, sy, sz);
        } catch (Throwable t) {
            SeedMapLog.error("Failed to build end city " + hit.x + " " + hit.z, t);
            return null;
        }
    }

    private List<StructurePiece> buildPieces(StructureHit hit) {
        Structure structure = hit.structure.value();
        ChunkPos chunkPos = new ChunkPos(hit.chunkX, hit.chunkZ);
        if (hit.structureId.equals("minecraft:end_city")) {
            Structure.GenerationContext ctx = context(structure, chunkPos);
            Rotation rotation = Rotation.getRandom(ctx.random());
            return EndCityReplica.build(world.templates, new BlockPos(hit.startX, hit.startY, hit.startZ), rotation, ctx.random());
        }
        HolderSet<Biome> biomes = structure.biomes();
        StructureStart start;
        if (hit.category == StructureCategory.STRONGHOLD) {
            synchronized (STRONGHOLD_LOCK) {
                start = generateStart(hit.structure, chunkPos, biomes::contains);
            }
        } else {
            start = generateStart(hit.structure, chunkPos, biomes::contains);
        }
        return start.isValid() ? start.getPieces() : List.of();
    }

    public void requestLoot(StructureHit hit) {
        if (hit.loot != null || hit.lootQueued) return;
        hit.lootQueued = true;
        Workers.execute(-1.0e9, () -> {
            try {
                hit.loot = LootProfile.of(buildPieces(hit), world.templates);
            } catch (Throwable t) {
                SeedMapLog.error("Failed to prepare integrity profile " + hit.structureId, t);
                hit.loot = LootProfile.empty();
            }
        });
    }

    public void requestDetails(StructureHit hit) {
        if (hit.details != null || hit.detailsQueued) return;
        hit.detailsQueued = true;
        Workers.execute(-1.0e9, () -> hit.details = buildDetails(hit));
    }

    static final class Region {
        volatile List<StructureHit> hits;
        volatile boolean queued;
        volatile long lastWanted;
    }

    public List<StructureHit> regionHits(SetInfo s, int rx, int rz, double priority) {
        long key = ((long) rx << 32) | (rz & 0xFFFFFFFFL);
        Region r = s.regions.computeIfAbsent(key, k -> new Region());
        r.lastWanted = System.currentTimeMillis();
        List<StructureHit> hits = r.hits;
        if (hits != null) return hits;
        if (!r.queued) {
            r.queued = true;
            Workers.execute(priority, () -> {
                try {
                    if (System.currentTimeMillis() - r.lastWanted > 3000) return;
                    r.hits = scanRegion(s, rx, rz);
                } finally {
                    r.queued = false;
                }
            });
        }
        return null;
    }

    private static final ThreadLocal<Boolean> INCOMPLETE = ThreadLocal.withInitial(() -> false);

    public List<StructureHit> scanRegion(SetInfo s, int rx, int rz) {
        INCOMPLETE.set(false);
        List<StructureHit> out = scanRegion0(s, rx, rz);
        return INCOMPLETE.get() ? null : out;
    }

    private List<StructureHit> scanRegion0(SetInfo s, int rx, int rz) {
        int size = s.regionChunks;
        int c0x = rx * size, c0z = rz * size;
        int c1x = c0x + size - 1, c1z = c0z + size - 1;
        List<StructureHit> out = new ArrayList<>();
        if (s.spread != null) {
            int sp = Math.max(1, s.spread.spacing());
            long seed = state.getLevelSeed();
            int gx0 = Math.floorDiv(c0x, sp), gx1 = Math.floorDiv(c1x, sp);
            int gz0 = Math.floorDiv(c0z, sp), gz1 = Math.floorDiv(c1z, sp);
            for (int gx = gx0; gx <= gx1; gx++) {
                for (int gz = gz0; gz <= gz1; gz++) {
                    ChunkPos p = s.spread.getPotentialStructureChunk(seed, gx * sp, gz * sp);
                    if (p.x() < c0x || p.x() > c1x || p.z() < c0z || p.z() > c1z) continue;
                    evaluate(s, p.x(), p.z()).ifPresent(out::add);
                }
            }
        } else if (s.rings != null) {
            return out;
        } else {
            for (int cx = c0x; cx <= c1x; cx++) {
                for (int cz = c0z; cz <= c1z; cz++) {
                    evaluate(s, cx, cz).ifPresent(out::add);
                }
            }
        }
        return out;
    }

    public CompletableFuture<List<StructureHit>> ringHits(SetInfo s) {
        CompletableFuture<List<StructureHit>> f = s.ringHits;
        if (f == null) {
            synchronized (s) {
                f = s.ringHits;
                if (f == null) {
                    f = Workers.submit(-1.0e10, () -> computeRingHits(s));
                    s.ringHits = f;
                }
            }
        }
        return f;
    }

    private List<StructureHit> computeRingHits(SetInfo s) {
        List<ChunkPos> positions = state.getRingPositionsFor(s.rings);
        if (positions == null) return List.of();

        List<StructureHit> out = new ArrayList<>();
        for (ChunkPos p : positions) {
            evaluate(s, p.x(), p.z()).ifPresent(out::add);
        }
        return Collections.unmodifiableList(out);
    }

    public List<SetInfo> setsFor(StructureCategory c) {
        List<SetInfo> out = new ArrayList<>();
        for (SetInfo s : sets) if (s.produces(c)) out.add(s);
        return out;
    }

    public Set<StructureCategory> categories() {
        Set<StructureCategory> out = new LinkedHashSet<>();
        for (SetInfo s : sets) out.addAll(s.categories);
        return out;
    }

    public String dimensionId() {
        return level.identifier().toString();
    }

    private static final class RetryLater extends RuntimeException {
        RetryLater() {
            super(null, null, false, false);
        }
    }
}
