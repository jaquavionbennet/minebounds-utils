import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.dialog.SimpleDialogScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.*;

/** A copy of the server's queue screen. Presses the added button once and returns its text before and after. */
public class Queue {
    public static Object run(Minecraft mc) {
        var common = new CommonDialogData(Component.literal("MineBounds"), Optional.empty(), false, false, DialogAction.NONE, List.of(), List.of());
        var leave = new ActionButton(new CommonButtonData(Component.literal("Leave the queue"), 150), Optional.empty());
        mc.gui.setScreen(new SimpleDialogScreen<>(null, new NoticeDialog(common, leave), null));
        String texts = "";
        for (var c : mc.gui.screen().children().toArray()) {
            if (c instanceof Button b && b.getMessage().getString().startsWith("Notify me")) {
                texts = b.getMessage().getString() + " > ";
                b.onPress(null);
                texts += b.getMessage().getString();
            }
        }
        return texts;
    }
}
