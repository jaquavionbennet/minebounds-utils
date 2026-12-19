package mbutils.modules;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import mbutils.Clicks;
import mbutils.Module;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/** Throwaway modules for tools/selftest.py. Never shipped. */
public final class All {
    static class Grab extends Module {
        Grab() { super("Grab", "Takes everything from the open menu", false); key = InputConstants.getKey("key.keyboard.o"); }
        @Override public void onPress() {
            var menu = mc.player.containerMenu;
            for (var s : menu.slots) if (s.container != mc.player.getInventory() && s.hasItem()) Clicks.quickMove(s.index);
        }
    }
    static class Thrower extends Module {
        Thrower() { super("Thrower", "Always fails", false); }
        @Override public void onPress() { throw new IllegalStateException("on purpose"); }
    }
    static class Auto extends Module {
        Auto() { super("Auto", "Reactive, must start off", true); }
        @Override public void onMenu(AbstractContainerScreen<?> s, String title) { Clicks.quickMove(0); }
    }
    public static List<Module> modules() {
        return List.of(new Grab(), new Thrower(), new Auto());
    }
}
