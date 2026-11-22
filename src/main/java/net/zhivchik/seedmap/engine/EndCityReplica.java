package net.zhivchik.seedmap.engine;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Tuple;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.structures.EndCityPieces.EndCityPiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.ArrayList;
import java.util.List;

final class EndCityReplica {
    private static final List<Tuple<Rotation, BlockPos>> TOWER_BRIDGES = List.of(
            new Tuple<>(Rotation.NONE, new BlockPos(1, -1, 0)),
            new Tuple<>(Rotation.CLOCKWISE_90, new BlockPos(6, -1, 1)),
            new Tuple<>(Rotation.COUNTERCLOCKWISE_90, new BlockPos(0, -1, 5)),
            new Tuple<>(Rotation.CLOCKWISE_180, new BlockPos(5, -1, 6)));
    private static final List<Tuple<Rotation, BlockPos>> FAT_TOWER_BRIDGES = List.of(
            new Tuple<>(Rotation.NONE, new BlockPos(4, -1, 0)),
            new Tuple<>(Rotation.CLOCKWISE_90, new BlockPos(12, -1, 4)),
            new Tuple<>(Rotation.COUNTERCLOCKWISE_90, new BlockPos(0, -1, 8)),
            new Tuple<>(Rotation.CLOCKWISE_180, new BlockPos(8, -1, 12)));

    private enum Gen { HOUSE_TOWER, TOWER, TOWER_BRIDGE, FAT_TOWER }

    private final StructureTemplateManager templates;
    private final RandomSource random;
    private boolean shipCreated;

    private EndCityReplica(StructureTemplateManager templates, RandomSource random) {
        this.templates = templates;
        this.random = random;
    }

    static List<StructurePiece> build(StructureTemplateManager templates, BlockPos origin, Rotation rotation, RandomSource random) {
        EndCityReplica r = new EndCityReplica(templates, random);
        List<StructurePiece> pieces = new ArrayList<>();
        EndCityPiece last = add(pieces, new EndCityPiece(templates, "base_floor", origin, rotation, true));
        last = add(pieces, r.piece(last, new BlockPos(-1, 0, -1), "second_floor_1", rotation, false));
        last = add(pieces, r.piece(last, new BlockPos(-1, 4, -1), "third_floor_1", rotation, false));
        last = add(pieces, r.piece(last, new BlockPos(-1, 8, -1), "third_roof", rotation, true));
        r.recursiveChildren(Gen.TOWER, 1, last, null, pieces);
        return pieces;
    }

    private static EndCityPiece add(List<StructurePiece> pieces, EndCityPiece p) {
        pieces.add(p);
        return p;
    }

    private EndCityPiece piece(EndCityPiece parent, BlockPos offset, String name, Rotation rotation, boolean overwrite) {
        EndCityPiece child = new EndCityPiece(templates, name, parent.templatePosition(), rotation, overwrite);
        BlockPos origin = parent.template().calculateConnectedPosition(parent.placeSettings(), offset, child.placeSettings(), BlockPos.ZERO);
        child.move(origin.getX(), origin.getY(), origin.getZ());
        return child;
    }

    private boolean recursiveChildren(Gen gen, int genDepth, EndCityPiece parent, BlockPos offset, List<StructurePiece> pieces) {
        if (genDepth > 8) return false;
        List<StructurePiece> childPieces = new ArrayList<>();
        if (generate(gen, genDepth, parent, offset, childPieces)) {
            boolean collision = false;
            int childTag = random.nextInt();
            for (StructurePiece child : childPieces) {
                child.setGenDepth(childTag);
                StructurePiece hit = StructurePiece.findCollisionPiece(pieces, child.getBoundingBox());
                if (hit == null || hit.getGenDepth() == parent.getGenDepth()) continue;
                collision = true;
                break;
            }
            if (!collision) {
                pieces.addAll(childPieces);
                return true;
            }
        }
        return false;
    }

    private boolean generate(Gen gen, int genDepth, EndCityPiece parent, BlockPos offset, List<StructurePiece> pieces) {
        return switch (gen) {
            case HOUSE_TOWER -> houseTower(genDepth, parent, offset, pieces);
            case TOWER -> tower(genDepth, parent, pieces);
            case TOWER_BRIDGE -> towerBridge(genDepth, parent, pieces);
            case FAT_TOWER -> fatTower(genDepth, parent, pieces);
        };
    }

    private boolean houseTower(int genDepth, EndCityPiece parent, BlockPos offset, List<StructurePiece> pieces) {
        if (genDepth > 8) return false;
        Rotation rotation = parent.placeSettings().getRotation();
        EndCityPiece last = add(pieces, piece(parent, offset, "base_floor", rotation, true));
        int numFloors = random.nextInt(3);
        if (numFloors == 0) {
            add(pieces, piece(last, new BlockPos(-1, 4, -1), "base_roof", rotation, true));
        } else if (numFloors == 1) {
            last = add(pieces, piece(last, new BlockPos(-1, 0, -1), "second_floor_2", rotation, false));
            last = add(pieces, piece(last, new BlockPos(-1, 8, -1), "second_roof", rotation, false));
            recursiveChildren(Gen.TOWER, genDepth + 1, last, null, pieces);
        } else if (numFloors == 2) {
            last = add(pieces, piece(last, new BlockPos(-1, 0, -1), "second_floor_2", rotation, false));
            last = add(pieces, piece(last, new BlockPos(-1, 4, -1), "third_floor_2", rotation, false));
            last = add(pieces, piece(last, new BlockPos(-1, 8, -1), "third_roof", rotation, true));
            recursiveChildren(Gen.TOWER, genDepth + 1, last, null, pieces);
        }
        return true;
    }

    private boolean tower(int genDepth, EndCityPiece parent, List<StructurePiece> pieces) {
        Rotation rotation = parent.placeSettings().getRotation();
        EndCityPiece last = add(pieces, piece(parent, new BlockPos(3 + random.nextInt(2), -3, 3 + random.nextInt(2)), "tower_base", rotation, true));
        last = add(pieces, piece(last, new BlockPos(0, 7, 0), "tower_piece", rotation, true));
        EndCityPiece bridgePiece = random.nextInt(3) == 0 ? last : null;
        int towerHeight = 1 + random.nextInt(3);
        for (int i = 0; i < towerHeight; ++i) {
            last = add(pieces, piece(last, new BlockPos(0, 4, 0), "tower_piece", rotation, true));
            if (i >= towerHeight - 1 || !random.nextBoolean()) continue;
            bridgePiece = last;
        }
        if (bridgePiece != null) {
            for (Tuple<Rotation, BlockPos> bridge : TOWER_BRIDGES) {
                if (!random.nextBoolean()) continue;
                EndCityPiece start = add(pieces, piece(bridgePiece, bridge.getB(), "bridge_end", rotation.getRotated(bridge.getA()), true));
                recursiveChildren(Gen.TOWER_BRIDGE, genDepth + 1, start, null, pieces);
            }
            add(pieces, piece(last, new BlockPos(-1, 4, -1), "tower_top", rotation, true));
        } else if (genDepth == 7) {
            add(pieces, piece(last, new BlockPos(-1, 4, -1), "tower_top", rotation, true));
        } else {
            return recursiveChildren(Gen.FAT_TOWER, genDepth + 1, last, null, pieces);
        }
        return true;
    }

    private boolean towerBridge(int genDepth, EndCityPiece parent, List<StructurePiece> pieces) {
        Rotation rotation = parent.placeSettings().getRotation();
        int bridgeLength = random.nextInt(4) + 1;
        EndCityPiece last = add(pieces, piece(parent, new BlockPos(0, 0, -4), "bridge_piece", rotation, true));
        last.setGenDepth(-1);
        int nextY = 0;
        for (int i = 0; i < bridgeLength; ++i) {
            if (random.nextBoolean()) {
                last = add(pieces, piece(last, new BlockPos(0, nextY, -4), "bridge_piece", rotation, true));
                nextY = 0;
                continue;
            }
            last = random.nextBoolean()
                    ? add(pieces, piece(last, new BlockPos(0, nextY, -4), "bridge_steep_stairs", rotation, true))
                    : add(pieces, piece(last, new BlockPos(0, nextY, -8), "bridge_gentle_stairs", rotation, true));
            nextY = 4;
        }
        if (shipCreated || random.nextInt(10 - genDepth) != 0) {
            if (!recursiveChildren(Gen.HOUSE_TOWER, genDepth + 1, last, new BlockPos(-3, nextY + 1, -11), pieces)) {
                return false;
            }
        } else {
            add(pieces, piece(last, new BlockPos(-8 + random.nextInt(8), nextY, -70 + random.nextInt(10)), "ship", rotation, true));
            shipCreated = true;
        }
        last = add(pieces, piece(last, new BlockPos(4, nextY, 0), "bridge_end", rotation.getRotated(Rotation.CLOCKWISE_180), true));
        last.setGenDepth(-1);
        return true;
    }

    private boolean fatTower(int genDepth, EndCityPiece parent, List<StructurePiece> pieces) {
        Rotation rotation = parent.placeSettings().getRotation();
        EndCityPiece last = add(pieces, piece(parent, new BlockPos(-3, 4, -3), "fat_tower_base", rotation, true));
        last = add(pieces, piece(last, new BlockPos(0, 4, 0), "fat_tower_middle", rotation, true));
        for (int i = 0; i < 2 && random.nextInt(3) != 0; ++i) {
            last = add(pieces, piece(last, new BlockPos(0, 8, 0), "fat_tower_middle", rotation, true));
            for (Tuple<Rotation, BlockPos> bridge : FAT_TOWER_BRIDGES) {
                if (!random.nextBoolean()) continue;
                EndCityPiece start = add(pieces, piece(last, bridge.getB(), "bridge_end", rotation.getRotated(bridge.getA()), true));
                recursiveChildren(Gen.TOWER_BRIDGE, genDepth + 1, start, null, pieces);
            }
        }
        add(pieces, piece(last, new BlockPos(-2, 8, -2), "fat_tower_top", rotation, true));
        return true;
    }
}
