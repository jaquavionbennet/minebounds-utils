import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.*;

/** Display entities around the camera while the world map is open, plus HUD texts. Read only. */
public class MapView {
    public static Object run(Minecraft mc) {
        StringBuilder o = new StringBuilder();
        Entity cam = mc.getCameraEntity();
        o.append("camera ").append(cam.position()).append(" rot ").append(cam.getYRot()).append("/").append(cam.getXRot()).append(" player ").append(mc.player.position()).append(" fov ").append(mc.options.fov().get())
         .append(" post ").append(mc.player.getActivePostEffects()).append(" screen ").append(mc.gui.screen()).append("\n");
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == cam || e.distanceTo(cam) > 40) continue;
            o.append(e.getType().toShortString()).append("#").append(e.getId()).append(" off ").append(e.position().subtract(cam.position()));
            if (e instanceof Display.TextDisplay t && t.textRenderState() != null) o.append(" text=").append(t.textRenderState().text());
            if (e instanceof Display.ItemDisplay d && d.itemRenderState() != null) {
                var s = d.itemRenderState().itemStack();
                o.append(" item=").append(s.get(DataComponents.ITEM_MODEL)).append(" cmd=").append(s.get(DataComponents.CUSTOM_MODEL_DATA)).append(" dye=").append(s.get(DataComponents.DYED_COLOR));
            }
            if (e instanceof Display d && d.renderState() != null) o.append(" tr=").append(d.renderState().transformation().get(1).getMatrix()).toString();
            o.append("\n");
        }
        return o.toString();
    }
}
