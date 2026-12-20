package mbutils.modules;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.SharedLibrary;

/** A button on the server's queue screen: a Windows notification once the player is in, or lost their place. */
public final class QueueAlert extends Module {
    private static final int SHOWN_MS = 30_000;
    /** The queue screen was the last one seen. */
    private boolean waiting;

    public QueueAlert() {
        super("Queue alert", "Sends a Windows notification when you get through the server's queue. There's also a button on the queue screen.", false);
        enabled = false;
        MbUtils.listen(ScreenEvent.Init.Post.class, e -> {
            if (Modules.get(name) == this) addButton(e);
        });
        // The player isn't in a world yet, so onTick doesn't run.
        MbUtils.listen(ClientTickEvent.Post.class, e -> {
            if (Modules.get(name) == this) watch();
        });
    }

    /** The server sends the screen again whenever the place in line changes. */
    private void addButton(ScreenEvent.Init.Post e) {
        AbstractWidget leave = leaveButton(e.getScreen());
        if (leave == null) return;
        boolean fits = leave.getRight() + 4 + 130 <= e.getScreen().width;
        e.addListener(Button.builder(label(), b -> {
            enabled = !enabled;
            Modules.save();
            b.setMessage(label());
        }).bounds(fits ? leave.getRight() + 4 : 4, fits ? leave.getY() : 4, 130, 20)
                .tooltip(Tooltip.create(Component.literal("Sends a Windows notification when you're in, or if you lose your place. Added by MineBounds Utils."))).build());
    }

    private static AbstractWidget leaveButton(Screen s) {
        if (!(s instanceof DialogScreen<?>)) return null;
        for (var child : s.children()) if (child instanceof Button b && b.getMessage().getString().equalsIgnoreCase("Leave the queue")) return b;
        return null;
    }

    private Component label() {
        return Component.literal("Notify me when in: " + (enabled ? "ON" : "OFF"));
    }

    private void watch() {
        Screen s = mc.gui.screen();
        if (leaveButton(s) != null) {
            waiting = true;
        } else if (waiting && mc.player != null && mc.level != null) {
            waiting = false;
            if (enabled) alert("You're in!", "You got through the queue. MineBounds is ready.");
        } else if (waiting && s instanceof DisconnectedScreen) {
            waiting = false;
            // Whoever is looking at the game sees it themselves, or pressed the button to leave.
            if (enabled && !mc.isWindowActive()) alert("You're out of the queue", "The connection to MineBounds ended. Join again to get back in line.");
        } else if (s instanceof TitleScreen || s instanceof JoinMultiplayerScreen) {
            waiting = false;
        }
    }

    /** Also makes the game's taskbar button blink, which is all there is on other systems. */
    static void alert(String title, String text) {
        long window = mc.getWindow().handle();
        SDLVideo.SDL_FlashWindow(window, SDLVideo.SDL_FLASH_UNTIL_FOCUSED);
        if (Platform.get() != Platform.WINDOWS) return;
        long owner = SDLProperties.SDL_GetPointerProperty(SDLVideo.SDL_GetWindowProperties(window), SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0);
        Thread t = new Thread(() -> {
            try {
                notifyWindows(owner, title, text);
            } catch (Exception | LinkageError e) {
                MbUtils.LOG.error("Could not show a notification", e);
            }
        }, "mbutils-notify");
        t.setDaemon(true);
        t.start();
    }

    /** Windows turns the balloon of a tray icon into a normal notification. The icon goes after a while. */
    private static void notifyWindows(long owner, String title, String text) throws InterruptedException {
        SharedLibrary shell = APIUtil.apiCreateLibrary("shell32"), user = APIUtil.apiCreateLibrary("user32");
        long notify = shell.getFunctionAddress("Shell_NotifyIconW"), loadIcon = user.getFunctionAddress("LoadIconW");
        if (owner == 0 || notify == 0 || loadIcon == 0) throw new IllegalStateException("not available");
        ByteBuffer data = MemoryUtil.memCalloc(976).order(ByteOrder.nativeOrder()); // NOTIFYICONDATAW on 64-bit Windows
        try {
            data.putInt(0, 976).putLong(8, owner).putInt(16, 0x4D42).putInt(20, 2 | 4 | 16); // an icon, a tooltip and a balloon
            data.putLong(32, JNI.invokePPP(0, 32516, loadIcon)); // the system's "information" icon
            put(data, 40, 128, "MineBounds");
            put(data, 304, 256, text);
            put(data, 820, 64, title);
            data.putInt(948, 1); // information, with the normal sound
            long address = MemoryUtil.memAddress(data);
            JNI.invokePI(2, address, notify); // One may still be there from less than SHOWN_MS ago.
            if (JNI.invokePI(0, address, notify) == 0) throw new IllegalStateException("refused");
            Thread.sleep(SHOWN_MS);
            JNI.invokePI(2, address, notify);
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    private static void put(ByteBuffer data, int at, int chars, String text) {
        data.put(at, text.substring(0, Math.min(text.length(), chars - 1)).getBytes(StandardCharsets.UTF_16LE));
    }
}
