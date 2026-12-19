import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.dialog.Dialog;

/** Dumps the open server dialog as JSON plus its widgets on screen. Read only. */
public class ReadDialog {
    public static Object run(Minecraft mc) throws Exception {
        Screen s = mc.gui.screen();
        if (s == null) return "no screen";
        StringBuilder out = new StringBuilder(s.getClass().getName() + " title=" + s.getTitle().getString() + "\n");
        for (Class<?> c = s.getClass(); c != Screen.class && c != null; c = c.getSuperclass())
            for (var f : c.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                Object v = f.get(s);
                if (v instanceof Dialog d)
                    out.append("DIALOG ").append(Dialog.DIRECT_CODEC.encodeStart(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), d).result().map(Object::toString).orElse("encode failed " + d)).append("\n");
            }
        walk(s, out, 0);
        return out.toString();
    }

    static void walk(net.minecraft.client.gui.components.events.ContainerEventHandler h, StringBuilder out, int depth) {
        for (var c : h.children()) {
            if (c instanceof AbstractWidget w) out.append("  ".repeat(depth)).append(w.getClass().getSimpleName()).append(" ").append(w.getX()).append(",").append(w.getY()).append(" ").append(w.getWidth()).append("x").append(w.getHeight()).append(" active=").append(w.active).append(" '").append(w.getMessage().getString()).append("'\n");
            else out.append("  ".repeat(depth)).append(c.getClass().getSimpleName()).append("\n");
            if (c instanceof net.minecraft.client.gui.components.events.ContainerEventHandler n) walk(n, out, depth + 1);
        }
    }
}
