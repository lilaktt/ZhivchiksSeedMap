package net.zhivchik.seedmap.mixin;

import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(StructurePlacement.class)
public interface StructurePlacementAccessor {
    @Invoker("frequency")
    float zhivchik$frequency();
}
