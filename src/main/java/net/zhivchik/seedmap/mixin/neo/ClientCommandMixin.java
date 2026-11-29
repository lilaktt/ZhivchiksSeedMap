//#if NEOFORGE
package net.zhivchik.seedmap.mixin.neo;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.zhivchik.seedmap.nav.RealmDetector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientCommandMixin {
    @Inject(method = "sendCommand", at = @At("HEAD"))
    private void zhivchik$sendCommand(String command, CallbackInfo ci) {
        RealmDetector.onCommand(command);
    }
}
//#endif
