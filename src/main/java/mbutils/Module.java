package mbutils;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/** One feature. Subclasses live in mbutils.modules and are listed in {@link mbutils.modules.All}. */
public abstract class Module {
    protected static final Minecraft mc = Minecraft.getInstance();

    public final String name, description;
    /** Reactive modules act without a key press: off by default, and paused while the player is idle. */
    public final boolean reactive;
    public boolean enabled;
    public InputConstants.Key key = InputConstants.UNKNOWN;

    protected Module(String name, String description, boolean reactive) {
        this.name = name;
        this.description = description;
        this.reactive = reactive;
        this.enabled = !reactive;
    }

    /** The module's key was pressed, in the world or with a container open. */
    public void onPress() {}

    /** Every client tick while in a world. */
    public void onTick() {}

    /** A server menu opened and its items have arrived. */
    public void onMenu(AbstractContainerScreen<?> screen, String title) {}

    /** A chat line arrived, formatting stripped. */
    public void onChat(String text) {}
}
