import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.*;

/** Entities the server keeps loaded far away, grouped by place, with their texts and models. Read only. */
public class Far {
    public static Object run(Minecraft mc) {
        Map<String, List<String>> at = new TreeMap<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof net.minecraft.world.entity.player.Player) continue;
            if (e.position().horizontalDistance() < 1 || e.position().subtract(mc.getCameraEntity().position()).horizontalDistance() < 150) continue;
            String d = e.getType().toShortString() + (e.isCustomNameVisible() || e.hasCustomName() ? " name=" + e.getCustomName().getString() : "");
            if (e instanceof Display.TextDisplay t && t.textRenderState() != null) d += " text=" + t.textRenderState().text().getString();
            if (e instanceof Display.ItemDisplay i && i.itemRenderState() != null) d += " " + i.itemRenderState().itemStack().get(DataComponents.ITEM_MODEL);
            if (e instanceof LivingEntity l) d += " head=" + l.getItemBySlot(EquipmentSlot.HEAD).get(DataComponents.ITEM_MODEL);
            at.computeIfAbsent(e.blockPosition().getX() + "," + e.blockPosition().getY() + "," + e.blockPosition().getZ(), k -> new ArrayList<>()).add(d);
        }
        StringBuilder o = new StringBuilder("camera " + mc.getCameraEntity().position() + "\n");
        at.forEach((k, v) -> o.append(k).append("  ").append(new TreeSet<>(v)).append(" n=").append(v.size()).append("\n"));
        return o.toString();
    }
}
