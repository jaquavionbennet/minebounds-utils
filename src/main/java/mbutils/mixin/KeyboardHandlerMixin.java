package mbutils.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import mbutils.MbUtils;
import mbutils.event.InputEvent;
import mbutils.event.ScreenEvent;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    // Fabric's own event doesn't say whether the screen used the key.
    @WrapOperation(method = "keyPress", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;keyPressed(Lnet/minecraft/client/input/KeyEvent;)Z"))
    private boolean mbutils$key(Screen screen, KeyEvent key, Operation<Boolean> game) {
        var e = new ScreenEvent.KeyPressed.Pre(screen, key);
        MbUtils.post(e);
        if (e.isCanceled() || game.call(screen, key)) return true;
        MbUtils.post(new ScreenEvent.KeyPressed.Post(screen, key));
        return false;
    }

    @WrapOperation(method = "charTyped", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;charTyped(Lnet/minecraft/client/input/CharacterEvent;)Z"))
    private boolean mbutils$character(Screen screen, CharacterEvent character, Operation<Boolean> game) {
        var e = new ScreenEvent.CharacterTyped.Pre(screen, character);
        MbUtils.post(e);
        return e.isCanceled() || game.call(screen, character);
    }

    // The last return: not if a screen used the key.
    @Inject(method = "keyPress", at = @At("TAIL"))
    private void mbutils$keyDone(CallbackInfo ci, @Local(argsOnly = true) long window, @Local(argsOnly = true) int action, @Local(argsOnly = true) KeyEvent key) {
        if (window != 0 && window == minecraft.getWindow().handle()) MbUtils.post(new InputEvent.Key(key, action));
    }
}
