import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;

/** Floating texts, fake players and click boxes within 150 blocks, to see how NPCs look to the client. */
public class Npcs {
    static String clean(String s) { StringBuilder o = new StringBuilder(); for (char c : s.toCharArray()) o.append(c == '\n' ? "/" : c < 0x2000 ? "" + c : c >= 0xE000 && c < 0xF900 || Character.isSurrogate(c) ? "~" : c < 0xA000 ? "" + c : String.format("{%x}", (int) c)); return o.toString(); }
    public static Object run(Minecraft mc) {
        StringBuilder o = new StringBuilder("me " + mc.player.blockPosition().toShortString() + "\n");
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == mc.player || e.distanceTo(mc.player) > 150) continue;
            String at = String.format("%s %.1f %.1f %.1f", e.getType().toShortString(), e.getX(), e.getY(), e.getZ());
            if (e instanceof Display.TextDisplay t && t.textRenderState() != null) o.append(at).append(" TEXT ").append(clean(t.textRenderState().text().getString())).append('\n');
            else if (e instanceof Player) o.append(at).append(" v").append(e.getUUID().version()).append(e.getUUID().version() == 4 ? "" : " " + clean(e.getName().getString())).append('\n');
            else if (e instanceof Interaction) o.append(at).append('\n');
        }
        return o;
    }
}
