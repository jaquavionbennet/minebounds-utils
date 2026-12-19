import java.io.*;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** While the world map is open, writes every icon's text and offset from the camera, 4 times a second. Read only. */
public class MapRecord {
    static int tick;
    public static Object run(Minecraft mc) throws Exception {
        var out = new PrintWriter(Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("mbutils/icons.tsv")));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
            if (++tick % 5 != 0 || mc.level == null || mc.getCameraEntity() == null || mc.getCameraEntity() == mc.player) return;
            Entity cam = mc.getCameraEntity();
            out.println("C\t" + System.currentTimeMillis() + "\t" + cam.getX() + "\t" + cam.getY() + "\t" + cam.getZ() + "\t" + mc.player.getActivePostEffects() + "\t" + mc.gui.screen());
            for (Entity x : mc.level.entitiesForRendering())
                if (x instanceof Display.TextDisplay t && t.textRenderState() != null && Math.abs(x.getY() - cam.getY()) < 60)
                    out.println("T\t" + x.getId() + "\t" + (x.getX() - cam.getX()) + "\t" + (x.getY() - cam.getY()) + "\t" + (x.getZ() - cam.getZ()) + "\t" + t.textRenderState().text().getString().replace("\n", "|"));
            out.flush();
        });
        return "recording";
    }
}
