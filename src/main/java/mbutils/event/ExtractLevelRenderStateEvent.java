package mbutils.event;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.state.level.LevelRenderState;

public record ExtractLevelRenderStateEvent(LevelRenderState getRenderState, Camera getCamera) implements Event {}
