package net.zhivchik.seedmap.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
//#if MC >= 26.3
import net.minecraft.world.level.levelgen.structure.placement.AbstractSpreadingStructurePlacement;
//#else
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
//#endif

//#if MC >= 26.3
@Mixin(AbstractSpreadingStructurePlacement.class)
//#else
@Mixin(StructurePlacement.class)
//#endif
public interface StructurePlacementAccessor {
    @Invoker("frequency")
    float zhivchik$frequency();
}
