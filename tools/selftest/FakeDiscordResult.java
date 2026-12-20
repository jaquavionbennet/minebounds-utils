import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;

/** Once the first card is in, the player writes in chat with a guild tag, then opens /guild. Once its name has shown twice, the module is switched off. */
public class FakeDiscordResult {
    static String guild(Object m) throws Exception { var f = m.getClass().getDeclaredField("guild"); f.setAccessible(true); return (String) f.get(m); }
    public static Object run(Minecraft mc) throws Exception {
        String got = System.getProperty("mbutils.discord.got");
        var m = mbutils.Modules.get("Discord status");
        String me = mc.player.getScoreboardName();
        if (got.lines().count() == 2) {
            m.onChat("AURA \uA8F9 \uA8EA  " + me + ": hi");
            if (!guild(m).equals("AURA")) return "no tag: " + guild(m);
            m.onChat("\uE001 You left the guild.");
            if (!guild(m).isEmpty()) return "not left: " + guild(m);
            m.onChat("\uE001 Created LUH. Invite friends with /guild invite <player>.");
            if (!guild(m).equals("LUH")) return "not created: " + guild(m);
            ItemStack head = new ItemStack(Items.PLAYER_HEAD);
            head.set(DataComponents.CUSTOM_NAME, Component.literal("\uE001The_Best 1"));
            head.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("ᴍᴇᴍʙᴇʀꜱ:1/20"), Component.literal("ʏᴏᴜʀ ʀᴀɴᴋ:Owner"))));
            m.onMenu(new ContainerScreen(ChestMenu.threeRows(99, mc.player.getInventory(), new SimpleContainer(head, ItemStack.EMPTY) {
                @Override public int getContainerSize() { return 27; }
                @Override public ItemStack getItem(int i) { return i < 2 ? super.getItem(i) : ItemStack.EMPTY; }
            }), mc.player.getInventory(), Component.empty()), "");
            m.onChat("\uA8F9 \uA8EA  " + me + ": You left the guild"); // Only chat, and without a tag: it stays.
            m.onChat("\uA8F9 \uA8EA  Someone: we disbanded");
        }
        if (got.lines().count() == 4) m.enabled = false;
        return got;
    }
}
