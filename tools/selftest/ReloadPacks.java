public class ReloadPacks {
    public static Object run(net.minecraft.client.Minecraft mc) {
        mc.gui.hud.getChat().clearMessages(false); // See gold() in selftest.py.
        mc.reloadResourcePacks();
        return "loading";
    }
}
