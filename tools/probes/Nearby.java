import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.*;

/** Item display models in the world, counted, with the first position of each. Read only. */
public class Nearby {
    public static Object run(Minecraft mc) {
        Map<String, Integer> n = new TreeMap<>(); Map<String, String> at = new HashMap<>();
        for (Entity e : mc.level.entitiesForRendering())
            if (e instanceof Display.ItemDisplay d && d.itemRenderState() != null) {
                String m = String.valueOf(d.itemRenderState().itemStack().get(DataComponents.ITEM_MODEL));
                n.merge(m, 1, Integer::sum); at.putIfAbsent(m, e.position() + " yaw " + e.getYRot());
            }
        StringBuilder o = new StringBuilder("player " + mc.player.position() + "\n");
        n.forEach((k, v) -> { if (!k.contains("modelengine")) o.append(v).append(" ").append(k).append(" ").append(at.get(k)).append("\n"); });
        return o.toString();
    }
}
