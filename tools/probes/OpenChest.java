import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Empties the test player and opens a server-style chest menu holding 5 stacks. Singleplayer only. */
public class OpenChest {
    public static SimpleContainer box;

    public static Object run(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null) return "singleplayer only";
        server.execute(() -> {
            var p = server.getPlayerList().getPlayer(mc.player.getUUID());
            p.getInventory().clearContent();
            var box = new SimpleContainer(27);
            for (int i = 0; i < 5; i++) {
                var stack = new ItemStack(Items.DIAMOND, 10 + i);
                stack.set(DataComponents.CUSTOM_NAME, Component.literal("Test gem " + i));
                box.setItem(i * 2, stack);
            }
            p.openMenu(new SimpleMenuProvider((id, inv, pl) -> ChestMenu.threeRows(id, inv, box), Component.literal("Test: Shop/1")));
        });
        return "opening";
    }
}
