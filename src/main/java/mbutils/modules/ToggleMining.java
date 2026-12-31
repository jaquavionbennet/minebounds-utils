package mbutils.modules;

import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import mbutils.event.ClientTickEvent;
import mbutils.event.InputEvent;
import net.minecraft.tags.ItemTags;
import java.lang.reflect.Field;
import net.minecraft.client.KeyMapping;

/**
 * Left-click with a pickaxe once to keep the attack key held, and again to let go. The game then mines exactly as when the button is
 * held: its own reach, breaking time and cooldowns. Nothing aims or moves. Lets go when a screen opens, the pickaxe isn't held, the
 * game loses focus, or after a minute without input.
 */
public final class ToggleMining extends Module {
    boolean on;

    public ToggleMining() {
        super("Toggle mining", "Left-click with your pickaxe to keep mining, left-click again to stop. Check the server's rules first.", true);
        // Comes before the game handles the click. A task scheduled now runs after it and before the next tick, at the start of the next frame.
        MbUtils.listen(InputEvent.MouseButton.Pre.class, e -> {
            if (Modules.get(name) != this) return;
            int before = clicks();
            mc.schedule(() -> {
                if (clicks() > before) on = !on && active(); // The second click is an ordinary click, and its release lets go.
                else if (on && !mc.options.keyAttack.isDown()) mc.options.keyAttack.setDown(true); // The release of the click that started it.
            });
        });
        MbUtils.listen(ClientTickEvent.Post.class, e -> {
            if (!on || Modules.get(name) != this) return;
            if (!active() || !mc.mouseHandler.isMouseGrabbed() || !mc.options.keyAttack.isDown()) stop();
        });
    }

    private boolean active() {
        return enabled && !Modules.idle() && Modules.allowedHere() && mc.player != null && mc.gui.screen() == null && mc.player.getMainHandItem().is(ItemTags.PICKAXES);
    }

    /** Presses of the attack key that the game hasn't used yet. A click in a screen doesn't count. */
    private static int clicks() {
        try {
            Field f = KeyMapping.class.getDeclaredField("clickCount");
            f.setAccessible(true);
            return f.getInt(mc.options.keyAttack);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    void stop() {
        on = false;
        mc.options.keyAttack.setDown(false);
    }
}
