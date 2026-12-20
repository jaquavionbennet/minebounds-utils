package mbutils.mixin;

import mbutils.MbUtils;
import mbutils.event.ClientPlayerNetworkEvent;
import mbutils.event.InputEvent;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    // Each is after the game's own checks and before it reads hitResult, which a listener may change.
    @Inject(method = "startAttack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getAttackAnimation()Lnet/minecraft/world/item/component/SwingAnimation;"))
    private void mbutils$attack(CallbackInfoReturnable<Boolean> cir) {
        MbUtils.post(new InputEvent.InteractionKeyMappingTriggered());
    }

    @Inject(method = "continueAttack", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;continueDestroyBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z"))
    private void mbutils$mine(CallbackInfo ci) {
        MbUtils.post(new InputEvent.InteractionKeyMappingTriggered());
    }

    @Inject(method = "startUseItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getInteractAnimation()Lnet/minecraft/world/item/component/SwingAnimation;"))
    private void mbutils$use(CallbackInfo ci) {
        MbUtils.post(new InputEvent.InteractionKeyMappingTriggered());
    }

    @Inject(method = "pickBlockOrEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;hasControlDown()Z"))
    private void mbutils$pick(CallbackInfo ci) {
        MbUtils.post(new InputEvent.InteractionKeyMappingTriggered());
    }

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;resetData()V", shift = At.Shift.AFTER))
    private void mbutils$left(CallbackInfo ci) {
        MbUtils.post(new ClientPlayerNetworkEvent.LoggingOut());
    }
}
