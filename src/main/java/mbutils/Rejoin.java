package mbutils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Server list button: retries the selected server every 10 seconds until a join succeeds. */
public final class Rejoin {
    private static final long EVERY_MS = 10_000, SHOW_REASON_MS = 2_000;

    private static ServerData target;
    private static long lastTry, failedAt;
    private static Button button;

    /** Also callable through the live link. */
    public static String run(Minecraft mc) {
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Init.Post.class, e -> {
            if (e.getScreen() instanceof JoinMultiplayerScreen s) e.addListener(makeButton(s));
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> tick(mc));
        if (mc.gui != null && mc.gui.screen() instanceof JoinMultiplayerScreen) showList(mc);
        return "Auto-rejoin added";
    }

    private static Button makeButton(JoinMultiplayerScreen screen) {
        button = Button.builder(label(), b -> {
            if (target != null) {
                target = null;
            } else {
                target = selected(screen);
                if (target == null) {
                    b.setMessage(Component.literal("Select a server first"));
                    return;
                }
                lastTry = 0;
            }
            b.setMessage(label());
        }).bounds(screen.width - 136, 6, 130, 20).build();
        return button;
    }

    private static ServerData selected(Screen screen) {
        for (var child : screen.children()) {
            if (child instanceof ServerSelectionList list && list.getSelected() instanceof ServerSelectionList.OnlineServerEntry entry)
                return entry.getServerData();
        }
        return null;
    }

    private static Component label() {
        if (target == null) return Component.literal("Auto-rejoin: OFF");
        long left = Math.max(0, lastTry + EVERY_MS - System.currentTimeMillis());
        return Component.literal("Rejoin in " + (left + 999) / 1000 + "s (stop)");
    }

    private static void showList(Minecraft mc) {
        mc.gui.setScreen(new JoinMultiplayerScreen(new TitleScreen()));
    }

    private static void tick(Minecraft mc) {
        if (target == null) return;
        long now = System.currentTimeMillis();
        Screen screen = mc.gui.screen();
        if (mc.player != null || screen instanceof TitleScreen) {
            target = null;
        } else if (screen instanceof DisconnectedScreen) {
            if (failedAt == 0) failedAt = now;
            if (now - failedAt >= SHOW_REASON_MS) showList(mc);
        } else {
            failedAt = 0;
            if (screen instanceof JoinMultiplayerScreen list) {
                button.setMessage(label());
                if (now - lastTry >= EVERY_MS) {
                    lastTry = now;
                    list.join(target);
                }
            }
        }
    }
}
