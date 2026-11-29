//#if NEOFORGE
package net.zhivchik.seedmap.mixin.neo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.zhivchik.seedmap.nav.IntegrityChecker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public class ClientInteractMixin {
    @Shadow @Final private Minecraft minecraft;

    @Unique
    private BlockState zhivchik$breaking;

    @Inject(method = "destroyBlock", at = @At("HEAD"))
    private void zhivchik$beforeDestroy(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        zhivchik$breaking = minecraft.level == null ? null : minecraft.level.getBlockState(pos);
    }

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void zhivchik$afterDestroy(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        BlockState state = zhivchik$breaking;
        zhivchik$breaking = null;
        if (cir.getReturnValueZ() && state != null) IntegrityChecker.onBlockBroken(pos, state);
    }

    @Inject(method = "useItemOn", at = @At("HEAD"))
    private void zhivchik$useItemOn(LocalPlayer player, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<?> cir) {
        IntegrityChecker.onUseBlock(player.level(), hit.getBlockPos());
    }

    @Inject(method = "attack", at = @At("HEAD"))
    private void zhivchik$attack(Player player, Entity target, CallbackInfo ci) {
        IntegrityChecker.onAttackEntity(target);
    }
}
//#endif
