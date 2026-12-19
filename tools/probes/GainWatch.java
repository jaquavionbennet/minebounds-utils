import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.BossEvent;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Logs every change of the HUD's text, each own block break and each system chat line, with the game tick, to mbutils/gains.log. Run again to stop. */
public class GainWatch {
    static List<String> prev = List.of();
    static BlockPos aim;
    static net.minecraft.world.level.block.state.BlockState was;
    static int tick;
    public static Object run(Minecraft mc) {
        if (System.getProperty("mbutils.gains") != null) { System.clearProperty("mbutils.gains"); return "stopped"; }
        String id = "" + System.nanoTime();
        System.setProperty("mbutils.gains", id);
        Path out = mc.gameDirectory.toPath().resolve("mbutils/gains.log");
        StringBuilder log = new StringBuilder();
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.LeftClickBlock.class, e -> { var s = mc.level.getBlockState(e.getPos()); if (!s.isAir()) { aim = e.getPos().immutable(); was = s; } });
        NeoForge.EVENT_BUS.addListener(ClientChatReceivedEvent.System.class, e -> { String s = e.getMessage().getString(); if (id.equals(System.getProperty("mbutils.gains")) && s.matches("(?s).*(Sold|\\+\\d|[Rr]eceived|[Ee]arned|[Ff]ound|[Bb]oost).*")) log.append(tick).append(" CHAT ").append(s.replace('\n', '/')).append('\n'); });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
            if (!id.equals(System.getProperty("mbutils.gains")) || mc.level == null) return;
            tick++;
            try {
                if (aim != null && mc.level.getBlockState(aim).isAir()) { log.append(tick).append(" BREAK ").append(was.getBlock().getDescriptionId()).append('\n'); aim = null; }
                var f = net.minecraft.client.gui.components.BossHealthOverlay.class.getDeclaredField("events"); f.setAccessible(true);
                List<String> now = new ArrayList<>();
                for (Object b : ((Map<?, ?>) f.get(mc.gui.hud.getBossOverlay())).values())
                    for (String s : ((BossEvent) b).getName().getString().split("[\\uE000-\\uF8FF\\x{F0000}-\\x{10FFFF}]+")) if (!s.isBlank() && s.length() > 1) now.add(s.strip());
                if (!now.equals(prev)) log.append(tick).append(" HUD ").append(String.join(" ¦ ", now)).append('\n');
                prev = now;
                if (tick % 40 == 0 && !log.isEmpty()) { Files.writeString(out, log, StandardOpenOption.CREATE, StandardOpenOption.APPEND); log.setLength(0); }
            } catch (Exception x) { System.clearProperty("mbutils.gains"); x.printStackTrace(); }
        });
        return "recording";
    }
}
