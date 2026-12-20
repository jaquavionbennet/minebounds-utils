package mbutils.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import mbutils.MbUtils;
import mbutils.event.ScreenEvent;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class GuiMixin {
    @Shadow
    private Screen screen;

    // At the start, because the game closes the old screen first. A canceled one must leave it as it is.
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void mbutils$open(CallbackInfo ci, @Local(argsOnly = true) LocalRef<Screen> next) {
        if (next.get() == null) return;
        var e = new ScreenEvent.Opening(screen, next.get());
        MbUtils.post(e);
        if (e.isCanceled()) ci.cancel();
        else next.set(e.getNewScreen());
    }

    @Inject(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", shift = At.Shift.AFTER))
    private void mbutils$drawn(CallbackInfo ci, @Local GuiGraphicsExtractor graphics) {
        MbUtils.post(new ScreenEvent.Render.Post(screen, graphics));
    }
}
