import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;

/** Everything the server draws on the HUD: boss bars, action bar, title, sidebar. Read only. */
public class Hud {
    public static Object run(Minecraft mc) throws Exception {
        StringBuilder o = new StringBuilder();
        dump(o, mc.gui.hud, 0);
        var sb = mc.level.getScoreboard();
        for (var slot : DisplaySlot.values()) if (sb.getDisplayObjective(slot) != null) {
            o.append("SLOT ").append(slot).append(" ").append(sb.getDisplayObjective(slot).getDisplayName().getString()).append("\n");
            for (var e : sb.listPlayerScores(sb.getDisplayObjective(slot))) o.append("   ").append(e.owner()).append(" ").append(e.display()).append(" ").append(e.value()).append("\n").append("");
        }
        return o.length() > 20000 ? o.substring(0, 20000) : o.toString();
    }
    static void dump(StringBuilder o, Object t, int d) throws Exception {
        for (Class<?> c = t.getClass(); c != Object.class; c = c.getSuperclass()) for (var f : c.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
            try { f.setAccessible(true); } catch (RuntimeException e) { continue; }
            Object v = f.get(t);
            if (v instanceof Component x) o.append(f.getName()).append(" = ").append(x).append("\n");
            else if (v != null && d == 0 && v.getClass().getSimpleName().contains("BossHealth")) dump(o, v, 1);
            else if (v instanceof java.util.Map<?, ?> m) for (Object x : m.values()) if (x instanceof net.minecraft.world.BossEvent b) o.append("BOSS ").append(b.getName().getString()).append("  <<").append(b.getName()).append(">>\n");
        }
    }
}
