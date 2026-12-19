import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.network.chat.*;
import net.minecraft.world.BossEvent;

/** Names of the server's commands and the text on the HUD. Sends nothing. */
public class Commands {
    static Object field(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) for (Field f : c.getDeclaredFields()) if (f.getName().equals(name)) { f.setAccessible(true); return f.get(o); }
        return null;
    }

    static List<Component> flat(Component c, List<Component> out) {
        out.add(c);
        for (Component s : c.getSiblings()) flat(s, out);
        return out;
    }

    public static Object run(Minecraft mc) throws Exception {
        StringBuilder o = new StringBuilder();
        var box = (net.minecraft.commands.SuggestionBox) field(mc.player.connection, "commandSuggestions");
        var names = new TreeSet<String>();
        for (var n : box.parse("", mc.player.connection.getSuggestionsProvider()).parseResults().getContext().getRootNode().getChildren())
            if (!n.getName().contains(":")) names.add(n.getName() + (n.getChildren().isEmpty() ? "" : n.getChildren().stream().map(k -> k.getName()).limit(6).toList().toString()));
        o.append(names.size()).append(" commands: ").append(String.join(" ", names)).append("\n");
        for (Object b : ((Map<?, ?>) field(mc.gui.hud.getBossOverlay(), "events")).values()) {
            StringBuilder line = new StringBuilder();
            for (Component part : flat(((BossEvent) b).getName(), new ArrayList<>())) {
                String t = part.plainCopy().getString().replaceAll("[\\uE000-\\uF8FF]|[\\x{F0000}-\\x{10FFFF}]", "");
                if (!t.isBlank()) line.append('[').append(String.valueOf(part.getStyle().getFont()).replaceAll(".*:|\\]", "")).append(' ').append(t).append("] ");
            }
            if (!line.isEmpty()) o.append("BAR ").append(line).append("\n");
        }
        return o + "level " + mc.player.experienceLevel + " " + mc.player.experienceProgress + " effects " + mc.player.getActiveEffects();
    }
}
