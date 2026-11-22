package net.zhivchik.seedmap.mixin;

import net.minecraft.world.level.levelgen.structure.StructurePiece;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(StructurePiece.class)
public interface StructurePieceInvoker {
    @Invoker("getWorldX")
    int zhivchik$worldX(int x, int z);

    @Invoker("getWorldY")
    int zhivchik$worldY(int y);

    @Invoker("getWorldZ")
    int zhivchik$worldZ(int x, int z);
}
