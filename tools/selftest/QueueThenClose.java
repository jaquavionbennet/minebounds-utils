import net.minecraft.client.Minecraft;

/** Queues clicks and closes the menu in the same tick: none of them may be sent. */
public class QueueThenClose {
    public static Object run(Minecraft mc) {
        mbutils.Modules.get("Grab").onPress();
        int queued = mbutils.Clicks.pending();
        mc.player.closeContainer();
        return queued;
    }
}
