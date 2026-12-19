package mbutils;

import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

/**
 * The only way modules touch items. Each entry is an ordinary vanilla click in the menu that is open on screen,
 * sent in order, one per tick. If the menu closes or a slot no longer holds what the module saw, the rest is dropped.
 */
public final class Clicks {
    private record Click(int containerId, int slot, int button, ContainerInput type, ItemStack expected) {}

    private static final ArrayDeque<Click> QUEUE = new ArrayDeque<>();

    /** Shift-click. */
    public static void quickMove(int slot) {
        add(slot, 0, ContainerInput.QUICK_MOVE);
    }

    /** Left-click: server menu buttons, or picking an item up. */
    public static void left(int slot) {
        add(slot, 0, ContainerInput.PICKUP);
    }

    /**
     * Queues a click on a slot as it looks now.
     * ponytail: expects the slot's current item, so a chain that fills a slot and then clicks it again gets dropped;
     * give add() an explicit expected stack when a module needs that.
     */
    public static void add(int slot, int button, ContainerInput type) {
        var menu = Minecraft.getInstance().player.containerMenu;
        if (!menu.isValidSlotIndex(slot) || slot < 0) throw new IllegalArgumentException("No slot " + slot);
        QUEUE.add(new Click(menu.containerId, slot, button, type, menu.getSlot(slot).getItem().copy()));
    }

    public static boolean busy() {
        return !QUEUE.isEmpty();
    }

    public static int pending() {
        return QUEUE.size();
    }

    public static void clear() {
        QUEUE.clear();
    }

    static void tick(Minecraft mc) {
        Click c = QUEUE.poll();
        if (c == null) return;
        var menu = mc.player.containerMenu;
        boolean onScreen = mc.gui.screen() instanceof AbstractContainerScreen<?> s && s.getMenu() == menu;
        if (!Modules.allowedHere() || Modules.idle() || !onScreen || menu.containerId != c.containerId
                || !ItemStack.isSameItemSameComponents(menu.getSlot(c.slot).getItem(), c.expected)) {
            MbUtils.LOG.info("Dropped {} queued clicks: menu or slot {} changed, or player idle", QUEUE.size() + 1, c.slot);
            QUEUE.clear();
            return;
        }
        mc.gameMode.handleContainerInput(c.containerId, c.slot, c.button, c.type, mc.player);
    }
}
