package mbutils;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(value = "mbutils", dist = Dist.CLIENT)
public final class MbUtils {
    public static final Logger LOG = LogUtils.getLogger();
    /** Set only by the Gradle dev client. */
    static final boolean DEV = Boolean.getBoolean("mbutils.dev");
    /** The development link. Its class is left out of the released jar, so there it can never be on. */
    private static boolean link;
    private static final KeyMapping MENU =
            new KeyMapping("key.mbutils.menu", InputConstants.KEY_RSHIFT, KeyMapping.Category.MISC);

    private static int announcedMenu = -1;

    public MbUtils(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> e.register(MENU));
        // Minecraft.getInstance() is still null in this constructor.
        modBus.addListener(FMLClientSetupEvent.class, e -> e.enqueueWork(() -> {
            Modules.init();
            Rejoin.run(Minecraft.getInstance());
            link = MbUtils.class.getResource("Bridge.class") != null && Modules.liveLink();
            if (link) Bridge.start();
        }));

        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(ClientTickEvent.Post.class, e -> tick(Minecraft.getInstance()));
        bus.addListener(InputEvent.MouseButton.Pre.class, e -> Modules.lastInput = System.currentTimeMillis());
        bus.addListener(ScreenEvent.KeyPressed.Pre.class, e -> Modules.lastInput = System.currentTimeMillis());
        bus.addListener(InputEvent.Key.class, e -> {
            Modules.lastInput = System.currentTimeMillis();
            if (e.getAction() == InputConstants.PRESS && Minecraft.getInstance().gui.screen() == null) press(InputConstants.getKey(e.getKeyEvent()));
        });
        // Post only fires when neither the screen nor a focused search box used the key.
        bus.addListener(ScreenEvent.KeyPressed.Post.class, e -> {
            if (e.getScreen() instanceof AbstractContainerScreen<?> && !e.getKeyEvent().repeat()) press(InputConstants.getKey(e.getKeyEvent()));
        });
        bus.addListener(ClientChatReceivedEvent.System.class, e -> chat(e.getMessage().getString(), e.isOverlay()));
        bus.addListener(ClientChatReceivedEvent.Player.class, e -> chat(e.getMessage().getString(), false));
        bus.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> Clicks.clear());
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
        while (MENU.consumeClick()) mc.gui.setScreen(new ModuleScreen());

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
