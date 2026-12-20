package mbutils.mixin;

import mbutils.MbUtils;
import mbutils.event.ScreenEvent;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
abstract class ScreenMixin {
    // Fabric's own event misses rebuildWidgets.
    @Inject(method = {"init(II)V", "rebuildWidgets"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;setInitialFocus()V", shift = At.Shift.AFTER))
    private void mbutils$made(CallbackInfo ci) {
        MbUtils.post(new ScreenEvent.Init.Post((Screen) (Object) this));
    }
}
