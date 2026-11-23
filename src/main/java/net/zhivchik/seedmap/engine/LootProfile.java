package net.zhivchik.seedmap.engine;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.zhivchik.seedmap.mixin.SinglePoolElementInvoker;
import net.zhivchik.seedmap.mixin.StructurePieceInvoker;
import net.zhivchik.seedmap.mixin.StructureTemplateAccessor;

import java.util.ArrayList;
import java.util.List;

public record LootProfile(List<BlockPos> containers, List<BlockPos> markerChests, List<BlockPos> elytraFrames, List<BlockPos> solids,
                          List<Block> solidBlocks) {
    private static final int MAX_SOLIDS = 256;

    public static LootProfile empty() {
        return new LootProfile(List.of(), List.of(), List.of(), List.of(), List.of());
    }

    public boolean isEmpty() {
        return containers.isEmpty() && markerChests.isEmpty() && elytraFrames.isEmpty();
    }

    private static boolean solid(BlockState state) {
//#if MC >= 26.3
        return !state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
//#else
        return state.blocksMotion();
//#endif
    }

    public static boolean isContainer(BlockState state) {
        Block b = state.getBlock();
        return b instanceof ChestBlock || b instanceof BarrelBlock;
    }

    static LootProfile of(List<StructurePiece> pieces, StructureTemplateManager templates) {
        List<BlockPos> containers = new ArrayList<>(), markers = new ArrayList<>(), elytra = new ArrayList<>(), solids = new ArrayList<>();
        List<BlockPos> allSolids = new ArrayList<>();
        List<Block> allBlocks = new ArrayList<>(), blocks = new ArrayList<>();
        for (StructurePiece piece : pieces) {
            if (piece instanceof TemplateStructurePiece tp) {
                addTemplate(tp.template(), tp.templatePosition(), tp.placeSettings(), containers, markers, elytra, allSolids, allBlocks);
            } else if (piece instanceof PoolElementStructurePiece pe && pe.getElement() instanceof SinglePoolElement se) {
                StructureTemplate t = ((SinglePoolElementInvoker) se).zhivchik$getTemplate(templates);
                addTemplate(t, pe.getPosition(), new StructurePlaceSettings().setRotation(pe.getRotation()), containers, markers, elytra, allSolids, allBlocks);
            } else if (piece.getType() == StructurePieceType.DESERT_PYRAMID_PIECE) {
                int[][] chests = {{12, 10}, {8, 10}, {10, 12}, {10, 8}};
                for (int[] c : chests) containers.add(world(piece, c[0], -11, c[1]));
                int[][] walls = {{0, 0, 10}, {20, 0, 10}, {10, 0, 0}, {10, 0, 20}};
                for (int[] w : walls) {
                    allSolids.add(world(piece, w[0], w[1], w[2]));
                    allBlocks.add(null);
                }
            } else if (piece.getType() == StructurePieceType.JUNGLE_PYRAMID_PIECE) {
                containers.add(world(piece, 8, -3, 3));
                containers.add(world(piece, 9, -3, 10));
                int[][] corners = {{0, 0, 0}, {11, 0, 0}, {0, 0, 14}, {11, 0, 14}};
                for (int[] w : corners) {
                    allSolids.add(world(piece, w[0], w[1], w[2]));
                    allBlocks.add(null);
                }
            }
        }

        int step = Math.max(1, allSolids.size() / MAX_SOLIDS);
        for (int i = 0; i < allSolids.size() && solids.size() < MAX_SOLIDS; i += step) {
            solids.add(allSolids.get(i));
            blocks.add(allBlocks.get(i));
        }
        return new LootProfile(List.copyOf(containers), List.copyOf(markers), List.copyOf(elytra), List.copyOf(solids),
                java.util.Collections.unmodifiableList(blocks));
    }

    private static BlockPos world(StructurePiece piece, int x, int y, int z) {
        StructurePieceInvoker inv = (StructurePieceInvoker) piece;
        return new BlockPos(inv.zhivchik$worldX(x, z), inv.zhivchik$worldY(y), inv.zhivchik$worldZ(x, z));
    }

    private static void addTemplate(StructureTemplate template, BlockPos origin, StructurePlaceSettings settings,
                                    List<BlockPos> containers, List<BlockPos> markers, List<BlockPos> elytra, List<BlockPos> solids,
                                    List<Block> blocks) {
        List<StructureTemplate.Palette> palettes = ((StructureTemplateAccessor) template).zhivchik$palettes();
        if (palettes.isEmpty()) return;
        StructureTemplate.Palette palette = settings.getRandomPalette(palettes, origin);
        for (StructureTemplate.StructureBlockInfo info : palette.blocks()) {
            BlockPos pos = StructureTemplate.calculateRelativePosition(settings, info.pos()).offset(origin);
            BlockState state = info.state();
            Block block = state.getBlock();
            if (isContainer(state)) {
                containers.add(pos);
            } else if (block == Blocks.STRUCTURE_BLOCK) {
//#if MC >= 1.21.5
                String meta = info.nbt() == null ? "" : info.nbt().getStringOr("metadata", "");
//#else
                String meta = info.nbt() == null ? "" : info.nbt().getString("metadata");
//#endif
                if (meta.startsWith("Elytra")) elytra.add(pos);
                else if (meta.toLowerCase().contains("chest")) markers.add(pos);
            } else if (!state.isAir() && block != Blocks.STRUCTURE_VOID && block != Blocks.JIGSAW
                    && solid(state) && state.getFluidState().isEmpty()) {
                solids.add(pos);
                blocks.add(block);
            }
        }
    }
}
