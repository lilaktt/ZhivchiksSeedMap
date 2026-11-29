//#if NEOFORGE
package net.zhivchik.seedmap.test.mixin;

import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public class BlockKeyboardMixin {
    @Inject(method = {"keyPress", "charTyped"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void zhivchikTest$ignoreRealKeyboard(CallbackInfo ci) {
        ci.cancel();
    }
}
//#endif
