import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.*;

/** All text displays and named entities near the player, and the locator bar's waypoints. */
public class Labels {
    static String esc(String s) { StringBuilder o = new StringBuilder(); s.codePoints().forEach(c -> { if (c >= 0xE000 && c <= 0xF8FF || c > 0xFFFF || c >= 0xA000 && c < 0xABFF) o.append(String.format("<%x>", c)); else if (c == '\n') o.append("/"); else o.appendCodePoint(c); }); return o.toString(); }
    public static Object run(Minecraft mc) throws Exception {
        StringBuilder o = new StringBuilder("me " + mc.player.blockPosition().toShortString() + "\n");
        for (var e : mc.level.entitiesForRendering()) {
            if (e instanceof Display.TextDisplay t) {
                var d = Display.TextDisplay.class.getDeclaredMethod("getText"); d.setAccessible(true);
                o.append(t.blockPosition().toShortString()).append(" text '").append(esc(((net.minecraft.network.chat.Component) d.invoke(t)).getString())).append("'\n");
            } else if (!(e instanceof net.minecraft.world.entity.player.Player) && e.hasCustomName()) o.append(e.blockPosition().toShortString()).append(" ").append(EntityType.getKey(e.getType()).getPath()).append(" '").append(esc(e.getCustomName().getString())).append("'\n");
        }
        var w = mc.player.connection.getWaypointManager();
        w.forEachWaypoint(mc.player, p -> {
            String pos = "";
            for (Class<?> c = p.getClass(); c != null; c = c.getSuperclass()) for (var f : c.getDeclaredFields()) try { f.setAccessible(true); if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && !f.getName().equals("icon")) pos += f.getName() + "=" + f.get(p) + " "; } catch (Exception x) {}
            o.append("waypoint ").append(p.getClass().getSimpleName()).append(" style ").append(p.icon().style).append(" color ").append(p.icon().color).append(" dist ").append(Math.sqrt(p.distanceSquared(mc.player))).append(" ").append(pos).append("\n");
        });
        return o;
    }
}
