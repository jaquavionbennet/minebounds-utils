import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.nbt.*;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** One menu step (mbutils/step.txt: "command x" or "click a,b,c,d") with server dialogs kept off screen for 4 seconds. DialogWatch logs the page. */
public class HiddenStep {
    static long until;
    static final java.util.function.Consumer<ScreenEvent.Opening> HIDE = e -> {
        if (System.currentTimeMillis() < until && e.getNewScreen() instanceof DialogScreen<?>) e.setCanceled(true);
    };
    public static Object run(Minecraft mc) throws Exception {
        if (mc.gui.screen() != null) return "player has a screen open, skipped";
        String[] step = Files.readString(mc.gameDirectory.toPath().resolve("mbutils/step.txt")).strip().split(" ", 2);
        until = System.currentTimeMillis() + 4000;
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Opening.class, HIDE);
        new Thread(() -> { try { Thread.sleep(4500); } catch (InterruptedException e) {} mc.execute(() -> NeoForge.EVENT_BUS.unregister(HIDE)); }).start();
        if (step[0].equals("command")) mc.player.connection.sendCommand(step[1]);
        else {
            CompoundTag t = new CompoundTag();
            t.putIntArray("id", Arrays.stream(step[1].split(",")).mapToInt(Integer::parseInt).toArray());
            mc.player.connection.send(new ServerboundCustomClickActionPacket(Identifier.parse("paper:click_callback"), Optional.of(t)));
        }
        return "sent " + step[0];
    }
}
