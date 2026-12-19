public class CloseScreen {
    public static Object run(net.minecraft.client.Minecraft mc) { if (mc.player != null && mc.gui.screen() != null) mc.player.closeContainer(); mc.gui.setScreen(null); return "ok"; }
}
