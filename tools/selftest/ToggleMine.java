import java.util.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** Clicks with a pickaxe in survival the way the game gets clicks (as queued tasks), and looks at the attack key and the block. */
public class ToggleMine {
    static int tick = -1;
    static List<String> r = new ArrayList<>();

    public static Object run(Minecraft mc) throws Exception {
        var m = mbutils.Modules.get("Toggle mining");
        var server = mc.getSingleplayerServer();
        var player = server.getPlayerList().getPlayers().getFirst();
        BlockPos at = mc.player.blockPosition().above().north();
        System.setProperty("mbutils.toggle", "running");
        Runnable stone = () -> server.execute(() -> server.overworld().setBlockAndUpdate(at, Blocks.STONE.defaultBlockState()));
        java.util.function.Consumer<Item> hold = item -> server.execute(() -> player.getInventory().setItem(player.getInventory().getSelectedSlot(), new ItemStack(item)));
        Runnable click = () -> mc.schedule(() -> mc.mouseHandler.onButton(mc.getWindow().handle(), new MouseButtonInfo(1, 0), 1));
        Runnable release = () -> mc.schedule(() -> mc.mouseHandler.onButton(mc.getWindow().handle(), new MouseButtonInfo(1, 0), 0));
        java.util.function.Consumer<String> note = s -> r.add(s + " " + mc.options.keyAttack.isDown());
        java.util.function.Consumer<String> block = s -> r.add(s + " " + server.overworld().getBlockState(at).isAir());
        tick = 0;
        ClientTickEvents.START_CLIENT_TICK.register(e -> {
            if (tick < 0) return;
            try {
                mc.player.setYRot(180);
                mc.player.setXRot(0);
                switch (tick++) {
                    case 0 -> { server.execute(() -> player.setGameMode(GameType.SURVIVAL)); hold.accept(Items.DIAMOND_PICKAXE); stone.run(); m.enabled = true; }
                    case 10, 62, 92, 100, 112, 122 -> click.run();
                    case 11, 63, 93, 101, 113, 123 -> release.run();
                    case 15 -> note.accept("held");
                    case 40 -> { block.accept("mined"); stone.run(); }
                    case 60 -> block.accept("next");
                    case 66 -> { note.accept("stopped"); stone.run(); }
                    case 90 -> { block.accept("left"); hold.accept(Items.STICK); }
                    case 96 -> { note.accept("stick"); hold.accept(Items.DIAMOND_PICKAXE); }
                    case 104 -> { note.accept("again"); mc.gui.setScreen(new InventoryScreen(mc.player)); }
                    case 107 -> { note.accept("screen"); mc.gui.setScreen(null); }
                    case 110 -> note.accept("after screen");
                    case 116 -> note.accept("held");
                    case 117 -> { var f = mbutils.Modules.class.getDeclaredField("lastInput"); f.setAccessible(true); f.setLong(null, 0); }
                    case 119 -> { note.accept("idle"); m.enabled = false; }
                    case 126 -> {
                        note.accept("off");
                        tick = -1;
                        server.execute(() -> { player.setGameMode(GameType.CREATIVE); server.overworld().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()); });
                        System.setProperty("mbutils.toggle", String.join("; ", r));
                        r.clear();
                    }
                    default -> {}
                }
            } catch (Exception x) {
                tick = -1;
                System.setProperty("mbutils.toggle", x.toString());
            }
        });
        return "started";
    }
}
