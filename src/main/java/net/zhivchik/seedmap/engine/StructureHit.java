package net.zhivchik.seedmap.engine;

import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.zhivchik.seedmap.catalog.StructureCategory;

public final class StructureHit {
    public final String structureId;
    public final StructureCategory category;
    public final Holder<Structure> structure;
    public final int setIndex;
    public final int chunkX, chunkZ;
    public final int x, y, z;

    public final int startX, startY, startZ;

    public volatile Details details;
    public volatile boolean detailsQueued;

    public volatile LootProfile loot;
    public volatile boolean lootQueued;

    public StructureHit(String structureId, StructureCategory category, Holder<Structure> structure, int setIndex,
                        int chunkX, int chunkZ, int x, int y, int z) {
        this(structureId, category, structure, setIndex, chunkX, chunkZ, x, y, z, x, y, z);
    }

    public StructureHit(String structureId, StructureCategory category, Holder<Structure> structure, int setIndex,
                        int chunkX, int chunkZ, int x, int y, int z, int startX, int startY, int startZ) {
        this.startX = startX;
        this.startY = startY;
        this.startZ = startZ;
        this.structureId = structureId;
        this.category = category;
        this.structure = structure;
        this.setIndex = setIndex;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public double distSqr(double px, double pz) {
        double dx = x - px, dz = z - pz;
        return dx * dx + dz * dz;
    }

    public String title() {
        String v = StructureCategory.variantLabel(structureId);
        return v.isEmpty() ? category.name() : category.name() + " (" + v + ")";
    }

    public long chunkKey() {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    public record Details(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, int pieces,
                          boolean endCityShip, boolean zombieVillage, int portalX, int portalY, int portalZ,
                          int shipX, int shipY, int shipZ) {
        public boolean hasPortal() {
            return portalY != Integer.MIN_VALUE;
        }
    }
}
