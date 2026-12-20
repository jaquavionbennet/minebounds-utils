public class Notified {
    public static Object run(net.minecraft.client.Minecraft mc) { return Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName().equals("mbutils-notify")).count(); }
}
