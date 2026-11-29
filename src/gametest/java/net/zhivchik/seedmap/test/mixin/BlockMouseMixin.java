//#if NEOFORGE
package net.zhivchik.seedmap.test.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class BlockMouseMixin {
    @Inject(method = {"onPress", "onButton", "onMove", "onScroll", "onDrop"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void zhivchikTest$ignoreRealMouse(CallbackInfo ci) {
        ci.cancel();
    }
}
//#endif
