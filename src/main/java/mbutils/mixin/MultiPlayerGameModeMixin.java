package mbutils.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import mbutils.MbUtils;
import mbutils.event.PlayerInteractEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    // The game tells its tutorial about every hit, creative or not, first or later, and always before the block breaks. Fabric's event misses the later ones.
    @Inject(method = {"startDestroyBlock", "continueDestroyBlock"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/tutorial/Tutorial;onDestroyBlock(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;F)V"))
    private void mbutils$hit(CallbackInfoReturnable<Boolean> cir, @Local(argsOnly = true) BlockPos at) {
        MbUtils.post(new PlayerInteractEvent.LeftClickBlock(minecraft.player, at));
    }
}
