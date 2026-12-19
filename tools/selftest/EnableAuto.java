import net.minecraft.client.Minecraft;

/** Toggles the reactive test module. */
public class EnableAuto {
    public static Object run(Minecraft mc) {
        var m = mbutils.Modules.get("Auto");
        return m.enabled = !m.enabled;
    }
}
