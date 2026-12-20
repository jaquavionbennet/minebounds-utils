package mbutils.mixin;

import mbutils.MbUtils;
import mbutils.event.RenderHudEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class HudMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    // Fabric's registry draws nothing while the HUD is hidden, and ours stays.
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void mbutils$drawn(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!(minecraft.gui.screen() instanceof LevelLoadingScreen)) MbUtils.post(new RenderHudEvent.Post(graphics));
    }
}
