package net.zhivchik.seedmap.engine;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.Util;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.LevelStorageSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SeedWorld implements AutoCloseable {
    public static final List<ResourceKey<Level>> DIMENSIONS = List.of(Level.OVERWORLD, Level.NETHER, Level.END);

    public final String key;
    public final long seed;
    public final boolean singleplayer;
    public final String presetId;
    public final RegistryAccess registries;
    public final StructureTemplateManager templates;
    private final Map<ResourceKey<Level>, DimensionGen> dims = new LinkedHashMap<>();
    private final List<AutoCloseable> closeables;
    private volatile boolean closed;

    private SeedWorld(String key, long seed, boolean singleplayer, String presetId, RegistryAccess registries,
                      StructureTemplateManager templates, List<AutoCloseable> closeables) {
        this.key = key;
        this.seed = seed;
        this.singleplayer = singleplayer;
        this.presetId = presetId;
        this.registries = registries;
        this.templates = templates;
        this.closeables = closeables;
    }

    public String shareId() {
        if (key.startsWith("mp|")) return key.substring(3);
        return key.startsWith("sp|") ? key : null;
    }

    public String scopeId() {
        if (key.startsWith("mp|")) {
            String rest = key.substring(3);
            int bar = rest.indexOf('|');
            return "mp|" + (bar >= 0 ? rest.substring(0, bar) : rest);
        }
        return key;
    }

    public DimensionGen dim(ResourceKey<Level> level) {
        DimensionGen d = dims.get(level);
        return d != null ? d : dims.get(Level.OVERWORLD);
    }

    public boolean hasDim(ResourceKey<Level> level) {
        return dims.containsKey(level);
    }

    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        closed = true;
        for (AutoCloseable c : closeables) {
            try {
                c.close();
            } catch (Exception e) {
                SeedMapLog.error("Failed to close generator resources", e);
            }
        }
    }

    public static SeedWorld fromServer(String key, MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        long seed = overworld.getSeed();
        SeedWorld w = new SeedWorld(key, seed, true, "server", server.registryAccess(), server.getStructureManager(), List.of());
        for (ResourceKey<Level> k : DIMENSIONS) {
            ServerLevel lvl = server.getLevel(k);
            if (lvl == null) continue;
            ServerChunkCache cs = lvl.getChunkSource();
            ChunkGeneratorStructureState st = cs.getGeneratorState();
            w.dims.put(k, new DimensionGen(w, k, cs.getGenerator(), cs.randomState(), st,
                    LevelHeightAccessor.create(lvl.getMinY(), lvl.getHeight())));
        }
        return w;
    }

    public static SeedWorld vanilla(String key, long seed, String presetId) throws Exception {
        long t0 = System.currentTimeMillis();
        List<AutoCloseable> closeables = new ArrayList<>();
        MultiPackResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA,
                List.of(ServerPacksSource.createVanillaPackSource()));
        closeables.add(resources);
        try {
            LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
            List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC));
            RegistryAccess.Frozen loadContext = layers.getAccessForLoading(RegistryLayer.WORLDGEN);
            List<HolderLookup.RegistryLookup<?>> contextLookups = TagLoader.buildUpdatedLookups(loadContext, staticTags);
            RegistryAccess.Frozen worldgen = RegistryDataLoader.load(resources, contextLookups,
                    RegistryDataLoader.WORLDGEN_REGISTRIES, Util.backgroundExecutor()).join();
            RegistryAccess.Frozen access = layers.replaceFrom(RegistryLayer.WORLDGEN, worldgen).compositeAccess();

            ResourceKey<WorldPreset> presetKey = ResourceKey.create(Registries.WORLD_PRESET, Identifier.withDefaultNamespace(presetId));
            WorldPreset preset = access.lookupOrThrow(Registries.WORLD_PRESET).get(presetKey)
                    .orElseGet(() -> access.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(
                            ResourceKey.create(Registries.WORLD_PRESET, Identifier.withDefaultNamespace("normal"))))
                    .value();
            WorldDimensions dimensions = preset.createWorldDimensions();

            Path cacheDir = FabricLoader.getInstance().getGameDir().resolve(".zhivchik_seedmap");
            LevelStorageSource storage = LevelStorageSource.createDefault(cacheDir);
            LevelStorageSource.LevelStorageAccess storageAccess;
            try {
                storageAccess = storage.createAccess("templates");
            } catch (Exception locked) {
                storageAccess = storage.createAccess("templates_" + ProcessHandle.current().pid());
            }
            closeables.add(storageAccess);
            StructureTemplateManager templates = new StructureTemplateManager(resources, storageAccess,
                    DataFixers.getDataFixer(), access.lookupOrThrow(Registries.BLOCK));

            SeedWorld w = new SeedWorld(key, seed, false, presetId, access, templates, closeables);
            for (ResourceKey<Level> k : DIMENSIONS) {
                ResourceKey<LevelStem> stemKey = ResourceKey.create(Registries.LEVEL_STEM, k.identifier());
                LevelStem stem = dimensions.get(stemKey).orElse(null);
                if (stem == null) continue;
                ChunkGenerator generator = stem.generator();
                DimensionType type = stem.type().value();

                RandomState randomState = generator instanceof NoiseBasedChunkGenerator noise
                        ? RandomState.create(noise.generatorSettings().value(), access.lookupOrThrow(Registries.NOISE), seed)
                        : RandomState.create(NoiseGeneratorSettings.dummy(), access.lookupOrThrow(Registries.NOISE), seed);
                ChunkGeneratorStructureState st = generator.createState(access.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
                st.ensureStructuresGenerated();
                w.dims.put(k, new DimensionGen(w, k, generator, randomState, st,
                        LevelHeightAccessor.create(type.minY(), type.height())));
            }
            SeedMapLog.info("Vanilla generator for seed {} ready in {} ms", seed, System.currentTimeMillis() - t0);
            return w;
        } catch (Exception | Error e) {
            for (AutoCloseable c : closeables) {
                try {
                    c.close();
                } catch (Exception ignored) {
                }
            }
            throw e;
        }
    }
}
