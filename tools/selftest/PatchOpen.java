import java.nio.file.*;
import java.util.List;
import net.minecraft.client.Minecraft;

/** Drops the file named in run/patch-file.txt on the Right Shift menu. */
public class PatchOpen {
    public static Object run(Minecraft mc) throws Exception {
        var make = mbutils.MbUtils.code().loadClass("mbutils.ModuleScreen").getDeclaredConstructor();
        make.setAccessible(true);
        var menu = (net.minecraft.client.gui.screens.Screen) make.newInstance();
        mc.gui.setScreen(menu);
        menu.onFilesDrop(List.of(Path.of(Files.readString(mc.gameDirectory.toPath().resolve("patch-file.txt")))));
        return "ok";
    }
}
