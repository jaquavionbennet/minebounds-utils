import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.BossEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Logs new HUD popup lines and changes in the overlay's count to mbutils/popups.log. Run again to stop. */
public class PopupWatch {
    static List<String> prev = List.of();
    static String last = "";
    public static Object run(Minecraft mc) {
        if (System.getProperty("mbutils.popups") != null) { System.clearProperty("mbutils.popups"); return "stopped"; }
        String id = "" + System.nanoTime();
        System.setProperty("mbutils.popups", id);
        Path out = mc.gameDirectory.toPath().resolve("mbutils/popups.log");
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
            if (!id.equals(System.getProperty("mbutils.popups"))) return;
            try {
                var f = net.minecraft.client.gui.components.BossHealthOverlay.class.getDeclaredField("events"); f.setAccessible(true);
                List<String> now = new ArrayList<>();
                for (Object b : ((Map<?, ?>) f.get(mc.gui.hud.getBossOverlay())).values())
                    for (String s : ((BossEvent) b).getName().getString().split("[\\uE000-\\uF8FF\\x{F0000}-\\x{10FFFF}]+")) if (s.contains("|")) now.add(s.strip());
                List<String> fresh = new ArrayList<>(now); for (String s : prev) fresh.remove(s); prev = now;
                var m = mbutils.Modules.get("Backpack overlay");
                var c = m.getClass().getDeclaredField("contents"); c.setAccessible(true);
                StringBuilder t = new StringBuilder();
                for (var x : ((Map<?, ?>) c.get(m)).entrySet()) { var n = x.getValue().getClass().getDeclaredField("count"); n.setAccessible(true); t.append(x.getKey().toString().replace("minecraft:", "")).append('=').append(n.get(x.getValue())).append(' '); }
                String r = "";
                if (!fresh.isEmpty()) r += System.currentTimeMillis() % 10000000 + " POPUP " + fresh + "\n";
                if (!t.toString().equals(last)) r += System.currentTimeMillis() % 10000000 + " COUNT " + (last = t.toString()) + "\n";
                if (!r.isEmpty()) Files.writeString(out, r, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (Exception x) { System.clearProperty("mbutils.popups"); x.printStackTrace(); }
        });
        return "recording";
    }
}
