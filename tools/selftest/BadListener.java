import mbutils.MbUtils;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RenderHudEvent;

/** A display that fails like one whose class is missing. Returns how often it has run so far. */
public class BadListener {
    public static Object run(Minecraft mc) {
        int before = (int) MbUtils.KEEP.getOrDefault("bad", 0);
        if (before == 0) MbUtils.listen(RenderHudEvent.Post.class, e -> {
            MbUtils.KEEP.merge("bad", 1, (a, b) -> (int) a + (int) b);
            throw new NoClassDefFoundError("test");
        });
        return before;
    }
}
