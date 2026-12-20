import java.util.*;
import net.minecraft.client.Minecraft;

/** What FakeCollectibles saw, and the messages about claims, oldest first. */
public class FakeCollectiblesResult {
    @SuppressWarnings("unchecked")
    public static Object run(Minecraft mc) throws Exception {
        var f = net.minecraft.client.gui.components.ChatComponent.class.getDeclaredField("allMessages");
        f.setAccessible(true);
        List<String> said = new ArrayList<>();
        for (var m : (List<net.minecraft.client.multiplayer.chat.GuiMessage>) f.get(mc.gui.hud.getChat())) if (m.content().getString().contains("claimed:")) said.addFirst(m.content().getString());
        return System.getProperty("mbutils.collectibles") + "\n" + String.join("\n", said);
    }
}
