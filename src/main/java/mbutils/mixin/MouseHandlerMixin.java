package mbutils.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import mbutils.MbUtils;
import mbutils.event.InputEvent;
import mbutils.event.ScreenEvent;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Inject(method = "onButton", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/FramerateLimitTracker;onInputReceived()V"))
    private void mbutils$button(CallbackInfo ci) {
        MbUtils.post(new InputEvent.MouseButton.Pre());
    }

    @WrapOperation(method = "onButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z"))
    private boolean mbutils$click(Screen screen, MouseButtonEvent click, boolean twice, Operation<Boolean> game) {
        var e = new ScreenEvent.MouseButtonPressed.Pre(screen, click);
        MbUtils.post(e);
        return e.isCanceled() || game.call(screen, click, twice);
    }

    @WrapOperation(method = "onScroll", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;mouseScrolled(DDDD)Z"))
    private boolean mbutils$scroll(Screen screen, double x, double y, double byX, double byY, Operation<Boolean> game) {
        var e = new ScreenEvent.MouseScrolled.Pre(screen, x, y, byY);
        MbUtils.post(e);
        return e.isCanceled() || game.call(screen, x, y, byX, byY);
    }
}
