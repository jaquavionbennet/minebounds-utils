import net.minecraft.client.Minecraft;

/** Points the next reload at the test's own server. The port comes from run/stats-port.txt. */
public class StatsServer {
    public static Object run(Minecraft mc) throws Exception {
        System.setProperty("mbutils.stats", "http://127.0.0.1:" + java.nio.file.Files.readString(mc.gameDirectory.toPath().resolve("stats-port.txt")).strip());
        return "ok";
    }
}
