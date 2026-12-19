import net.minecraft.client.Minecraft;

/** Everything the client knows about the backpack item, and the open container. Read only. */
public class Backpack {
    public static Object run(Minecraft mc) {
        StringBuilder o = new StringBuilder();
        var inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            var s = inv.getItem(i);
            if (s.isEmpty()) continue;
            boolean bag = s.getHoverName().getString().contains("Backpack");
            o.append(i).append(" ").append(s.getCount()).append("x ").append(s.getItem()).append(" ").append(s.getHoverName().getString()).append("\n");
            if (bag) s.getComponents().forEach(c -> { String v = String.valueOf(c.value()); o.append("   ").append(c.type()).append(" = ").append(v, 0, Math.min(700, v.length())).append("\n"); });
        }
        o.append("menu ").append(mc.player.containerMenu.getClass().getSimpleName()).append(" screen ").append(mc.gui.screen());
        return o.toString();
    }
}
