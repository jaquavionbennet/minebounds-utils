package mbutils.modules;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mbutils.MbUtils;
import mbutils.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Reads the server's /guild and /guild members menus without showing them. They're closed as soon as their items are in. */
final class GuildMenu {
    private static final Minecraft mc = Minecraft.getInstance();
    private static final long ANSWER_MS = 5_000, PAUSE_MS = 300;
    private static final Pattern VAULT = Pattern.compile("(?m)^ᴠᴀᴜʟᴛ: *\\D*([\\d,]+)"), RANK = Pattern.compile("(?m)^ʀᴀɴᴋ: *(.+)$"),
            JOINED = Pattern.compile("(?m)^ᴊᴏɪɴᴇᴅ: *(.+)$"), STATUS = Pattern.compile("(?m)^ꜱᴛᴀᴛᴜꜱ: *(.+)$");

    record Member(String name, String rank, String joined, boolean online) {}

    /** What the last reading found. */
    record Guild(String name, long vault, List<Member> members) {}

    static Guild last;
    /** Told about every reading: what was known before, or null, and what is now. */
    static BiConsumer<Guild, Guild> changed = (before, now) -> {};

    private enum Step { NONE, MAIN, MEMBERS }

    private static Step step = Step.NONE;
    /** The next command, sent PAUSE_MS after the last close: the server may run a command before a close sent just ahead of it. */
    private static String command;
    private static long sentAt, closedAt;
    private static boolean opened;
    private static String name;
    private static long vault;

    private GuildMenu() {}

    /** Called once by the modules, so that the listeners belong to this version of the mod. */
    static void init() {
        MbUtils.listen(ScreenEvent.Opening.class, e -> {
            if (step == Step.NONE || command != null || opened || !(e.getNewScreen() instanceof AbstractContainerScreen<?> s) || s.getMenu().containerId == 0) return;
            opened = true;
            e.setCanceled(true);
        });
        MbUtils.listen(ClientTickEvent.Post.class, e -> tick());
    }

    static boolean busy() {
        return step != Step.NONE || System.currentTimeMillis() - closedAt < PAUSE_MS;
    }

    static void read() {
        if (busy() || !Modules.allowedHere() || mc.player.containerMenu != mc.player.inventoryMenu) return;
        ask(Step.MAIN, "guild");
    }

    private static void ask(Step next, String with) {
        step = next;
        opened = false;
        command = with;
    }

    private static void tick() {
        if (step == Step.NONE) return;
        if (mc.player == null) {
            step = Step.NONE;
            return;
        }
        if (command != null) {
            if (System.currentTimeMillis() - closedAt < PAUSE_MS) return;
            sentAt = System.currentTimeMillis();
            mc.player.connection.sendCommand(command);
            command = null;
            return;
        }
        AbstractContainerMenu menu = mc.player.containerMenu;
        boolean open = opened && menu != mc.player.inventoryMenu;
        List<ItemStack> items = !open ? List.of()
                : menu.slots.stream().filter(s -> s.container != mc.player.getInventory() && s.hasItem()).map(s -> s.getItem()).toList();
        if (items.isEmpty() && System.currentTimeMillis() - sentAt <= ANSWER_MS) return;
        if (open) {
            // Not player.closeContainer(): that would also close whatever the player has on screen.
            mc.player.connection.send(new ServerboundContainerClosePacket(menu.containerId));
            mc.player.containerMenu = mc.player.inventoryMenu;
            closedAt = System.currentTimeMillis();
        }
        Step was = step;
        step = Step.NONE;
        if (items.isEmpty()) return; // No guild, or no answer.
        if (was == Step.MAIN) {
            name = null;
            for (ItemStack item : items) {
                Matcher m = VAULT.matcher(lore(item));
                if (name != null || !m.find()) continue;
                name = AutoUpgrade.visible(item.getHoverName().getString()).strip();
                vault = Long.parseLong(m.group(1).replace(",", ""));
            }
            if (name != null) ask(Step.MEMBERS, "guild members");
            return;
        }
        // ponytail: one page of members; guilds that outgrow it need the menu's next page read too.
        List<Member> members = new ArrayList<>();
        for (ItemStack item : items) {
            String lore = lore(item), rank = find(RANK, lore), status = find(STATUS, lore);
            if (rank != null && status != null)
                members.add(new Member(AutoUpgrade.visible(item.getHoverName().getString()).strip(), rank, find(JOINED, lore), status.equals("Online")));
        }
        if (members.isEmpty()) return;
        Guild before = last;
        last = new Guild(name, vault, members);
        changed.accept(before, last);
    }

    private static String find(Pattern p, String in) {
        Matcher m = p.matcher(in);
        return m.find() ? m.group(1).strip() : null;
    }

    private static String lore(ItemStack item) {
        var lore = item.get(DataComponents.LORE);
        return lore == null ? "" : String.join("\n", lore.lines().stream().map(l -> AutoUpgrade.visible(l.getString()).strip()).toList());
    }
}
