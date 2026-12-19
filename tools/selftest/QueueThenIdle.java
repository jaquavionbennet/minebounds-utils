import net.minecraft.client.Minecraft;

/** Queues clicks, then pretends the last input was long ago. */
public class QueueThenIdle {
    public static Object run(Minecraft mc) throws Exception {
        mbutils.Modules.get("Grab").onPress();
        var f = mbutils.Modules.class.getDeclaredField("lastInput");
        f.setAccessible(true);
        f.setLong(null, 0);
        return mbutils.Clicks.pending();
    }
}
