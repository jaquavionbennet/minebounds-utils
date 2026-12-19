import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.*;

/** Everything close to the player that isn't a player: names, texts and item models, to find deployed pets. */
public class Pets {
    public static Object run(Minecraft mc) {
        StringBuilder o = new StringBuilder("riders " + mc.player.getPassengers().stream().map(x -> x.getType().toShortString()).toList() + "\n");
        List<Entity> near = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) if (!(e instanceof net.minecraft.world.entity.player.Player) && e.distanceTo(mc.player) < 8) near.add(e);
        near.sort(Comparator.comparingDouble(e -> e.distanceTo(mc.player)));
        for (Entity e : near.subList(0, Math.min(40, near.size()))) {
            o.append(String.format("%.1f %s %s", e.distanceTo(mc.player), e.getType().toShortString(), e.hasCustomName() ? e.getCustomName().getString() : ""));
            if (e instanceof Display.TextDisplay t && t.textRenderState() != null) o.append(" TEXT ").append(t.textRenderState().text().getString());
            if (e instanceof Display.ItemDisplay d) { var s = d.getSlot(0); if (s != null) o.append(" ITEM ").append(s.get().getHoverName().getString()).append(' ').append(s.get().get(DataComponents.ITEM_MODEL)); }
            if (e instanceof LivingEntity l) for (EquipmentSlot s : EquipmentSlot.values()) if (!l.getItemBySlot(s).isEmpty()) o.append(" ").append(s).append('=').append(l.getItemBySlot(s).get(DataComponents.ITEM_MODEL));
            o.append('\n');
        }
        return o;
    }
}
