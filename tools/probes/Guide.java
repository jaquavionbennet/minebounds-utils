import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.*;

/** The quest arrows the server draws in the world: position and direction. Read only. */
public class Guide {
    public static Object run(Minecraft mc) {
        StringBuilder o = new StringBuilder("player " + mc.player.position() + " camera self=" + (mc.getCameraEntity() == mc.player) + " post " + mc.player.getActivePostEffects() + "\n");
        for (Entity e : mc.level.entitiesForRendering())
            if (e instanceof Display.ItemDisplay d && d.itemRenderState() != null) {
                var s = d.itemRenderState().itemStack();
                String m = String.valueOf(s.get(DataComponents.ITEM_MODEL));
                if (!m.contains("guide") && !m.contains("route") && !m.contains("arrow") && !m.contains("objective")) continue;
                o.append(m).append("#").append(e.getId()).append(" at ").append(e.position()).append(" rot ").append(e.getYRot()).append("/").append(e.getXRot());
                if (d.renderState() != null) { var t = d.renderState().transformation().get(1); o.append(" left ").append(t.leftRotation()).append(" scale ").append(t.scale()).append(" tr ").append(t.translation()); }
                o.append(" cmd ").append(s.get(DataComponents.CUSTOM_MODEL_DATA)).append("\n");
            }
        return o.toString();
    }
}
