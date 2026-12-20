import net.minecraft.client.Minecraft;

/** Points the next reload's patcher at the test's own server. The port comes from run/github-port.txt. */
public class FakeGitHub {
    public static Object run(Minecraft mc) throws Exception {
        System.setProperty("mbutils.github", "http://127.0.0.1:" + java.nio.file.Files.readString(mc.gameDirectory.toPath().resolve("github-port.txt")).strip());
        return "ok";
    }
}
