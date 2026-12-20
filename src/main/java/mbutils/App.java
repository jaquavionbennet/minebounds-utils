package mbutils;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Where everything that can be replaced starts. */
public final class App {
    /** The compiler copies the number, so this is what {@link MbUtils} was like when this code was built. */
    public static final int NEEDS = MbUtils.HOST;

    /** The development link. Its class is left out of the released jar, so there it can never be on. */
    private static boolean link;
    private static int announcedMenu = -1;

    public static void start() {
        Modules.init();
        Rejoin.run(Minecraft.getInstance());
        MbUtils.listen(ClientTickEvent.Post.class, e -> tick(Minecraft.getInstance()));
        MbUtils.listen(InputEvent.MouseButton.Pre.class, e -> Modules.lastInput = System.currentTimeMillis());
        MbUtils.listen(ScreenEvent.KeyPressed.Pre.class, e -> Modules.lastInput = System.currentTimeMillis());
        MbUtils.listen(InputEvent.Key.class, e -> {
            Modules.lastInput = System.currentTimeMillis();
            if (e.getAction() == InputConstants.PRESS && Minecraft.getInstance().gui.screen() == null) press(InputConstants.getKey(e.getKeyEvent()));
        });
        // Post only fires when neither the screen nor a focused search box used the key.
        MbUtils.listen(ScreenEvent.KeyPressed.Post.class, e -> {
            if (e.getScreen() instanceof AbstractContainerScreen<?> && !e.getKeyEvent().repeat()) press(InputConstants.getKey(e.getKeyEvent()));
        });
        MbUtils.listen(ClientChatReceivedEvent.System.class, e -> chat(e.getMessage().getString(), e.isOverlay()));
        MbUtils.listen(ClientChatReceivedEvent.Player.class, e -> chat(e.getMessage().getString(), false));
        MbUtils.listen(ClientPlayerNetworkEvent.LoggingOut.class, e -> Clicks.clear());
        link = Modules.liveLink() && hasBridge();
        if (link) Bridge.start();
    }

    private static boolean hasBridge() {
        try {
            Class.forName("mbutils.Bridge", false, App.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static void press(InputConstants.Key key) {
        if (Minecraft.getInstance().player == null || key.equals(InputConstants.UNKNOWN)) return;
        Modules.each(m -> { if (m.key.equals(key)) m.onPress(); });
    }

    private static void chat(String text, boolean overlay) {
        if (link) Bridge.remember(overlay ? "[actionbar] " + text : text);
        if (!overlay) Modules.each(m -> m.onChat(text));
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        while (MbUtils.MENU.consumeClick()) mc.gui.setScreen(new ModuleScreen());

        if (mc.gui.screen() instanceof AbstractContainerScreen<?> s && s.getMenu().containerId != 0) {
            // Contents arrive in a packet after the menu opens; an entirely empty menu is never announced.
            boolean filled = s.getMenu().slots.stream().anyMatch(x -> x.container != mc.player.getInventory() && x.hasItem());
            if (filled && announcedMenu != s.getMenu().containerId) {
                announcedMenu = s.getMenu().containerId;
                Modules.each(m -> m.onMenu(s, s.getTitle().getString()));
            }
            if (link && filled && mc.player.tickCount % 10 == 0) Bridge.record(mc, s);
        } else {
            announcedMenu = -1;
        }
        Modules.each(Module::onTick);
        Clicks.tick(mc);
    }
}
