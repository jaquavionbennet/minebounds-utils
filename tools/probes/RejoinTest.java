import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.*;
import net.minecraft.client.multiplayer.*;

/** Dev client only: selects a server that refuses connections, then clicks the auto-rejoin button. */
public class RejoinTest {
    public static Object run(Minecraft mc) {
        var servers = new ServerList(mc);
        servers.load();
        if (servers.size() == 0) { servers.add(new ServerData("Refuses", "127.0.0.1:1", ServerData.Type.OTHER), false); servers.save(); }
        var screen = new JoinMultiplayerScreen(new TitleScreen());
        mc.gui.setScreen(screen);
        Button rejoin = null;
        for (var c : screen.children()) if (c instanceof Button b && b.getMessage().getString().contains("ejoin")) rejoin = b;
        rejoin.onPress(null);
        String unselected = rejoin.getMessage().getString();
        for (var c : screen.children()) if (c instanceof ServerSelectionList l) l.setSelected(l.children().get(0));
        rejoin.onPress(null);
        return unselected + " / " + rejoin.getMessage().getString();
    }
}
