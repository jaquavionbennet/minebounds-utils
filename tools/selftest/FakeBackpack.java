import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.*;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Opens a pretend 18-slot backpack, then mines, gets HUD popups, an area effect, a refused break and a sale. */
public class FakeBackpack {
    static int tick;
    static final StringBuilder log = new StringBuilder();
    static final ServerBossEvent hud = new ServerBossEvent(UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);

    static ItemStack paper(String name, String lore) {
        ItemStack s = new ItemStack(Items.PAPER);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        s.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(lore))));
        return s;
    }
    static void open(Minecraft mc, ItemStack... items) {
        var box = new SimpleContainer(54);
        for (int i = 0; i < items.length; i++) box.setItem(i, items[i]);
        for (int i = 18; i < 45; i++) box.setItem(i, paper("ʟᴏᴄᴋᴇᴅ", "ᴜᴘɢʀᴀᴅᴇ ꜰʀᴏᴍ ᴘᴇʀᴄʏ"));
        box.setItem(49, paper("ᴄʟᴏꜱᴇ", "x"));
        box.setItem(51, paper("ɴᴇxᴛ ᴘᴀɢᴇ", "→ ʟᴇꜰᴛ-ᴄʟɪᴄᴋ ᴛᴏ ɢᴏ ᴛᴏ ᴘᴀɢᴇ 2"));
        mc.gui.setScreen(new ContainerScreen(ChestMenu.sixRows(77, mc.player.getInventory(), box), mc.player.getInventory(), Component.literal("\uE105\uE102ꦆ")));
    }
    static void popup(Minecraft mc, String s) {
        hud.setName(Component.literal("\uE001" + s + "\uE001"));
        mc.gui.hud.getBossOverlay().update(ClientboundBossEventPacket.createUpdateNamePacket(hud));
    }
    static void mine(Minecraft mc, BlockPos p) { mc.gameMode.startDestroyBlock(p, Direction.UP); }
    static void set(Minecraft mc, BlockPos p, net.minecraft.world.level.block.Block b) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> server.overworld().setBlockAndUpdate(p, b.defaultBlockState()));
    }
    static void note(String what) throws Exception {
        var m = mbutils.Modules.get("Backpack overlay");
        var f = m.getClass().getDeclaredField("contents"); f.setAccessible(true);
        List<String> r = new ArrayList<>();
        for (var e : ((Map<?, ?>) f.get(m)).entrySet()) { var c = e.getValue().getClass().getDeclaredField("count"); c.setAccessible(true); r.add(e.getKey().toString().replace("minecraft:", "") + "=" + c.get(e.getValue())); }
        var free = m.getClass().getDeclaredMethod("freeSlots"); free.setAccessible(true);
        log.append(what).append(": ").append(r).append(" free ").append(free.invoke(m)).append("\n");
    }

    public static Object run(Minecraft mc) {
        System.setProperty("mbutils.backpack", "running");
        BlockPos at = mc.player.blockPosition().offset(2, 0, 2);
        mc.gui.hud.getBossOverlay().reset();
        mc.gui.hud.getBossOverlay().update(ClientboundBossEventPacket.createAddPacket(hud));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, e -> {
            try {
                switch (tick++) {
                    case 0 -> { for (int i = 0; i < 4; i++) set(mc, at.above(i), i == 3 ? Blocks.COAL_BLOCK : Blocks.COPPER_ORE); for (int i = 0; i < 3; i++) set(mc, at.offset(1, i, 0), Blocks.GRANITE); set(mc, at.offset(0, 0, 3), Blocks.STONE); }
                    case 20 -> open(mc, new ItemStack(Items.STONE, 64), new ItemStack(Items.STONE, 64), new ItemStack(Items.COPPER_ORE, 63), paper("Rare Map", "x"));
                    case 10 -> popup(mc, "ʀᴇꜰɪɴᴇ | Stone x9 | +9 Gems | +41.40%");
                    case 21, 22 -> note("first opening");
                    case 25 -> { note("opened"); mc.gui.setScreen(null); }
                    case 30 -> { mine(mc, at); mine(mc, at.above()); } // Two in one tick, as in turbo.
                    case 33 -> mine(mc, at.above(3));
                    case 45 -> { note("mined"); popup(mc, "ꜰᴏʀᴛᴜɴᴇ | Copper Ore x3\uE002ꜱᴘᴇᴄᴜʟᴀᴛᴏʀ | Coal Block 14 (1.78x)"); }
                    case 55 -> { note("popups"); for (int i = 0; i < 3; i++) set(mc, at.offset(1, i, 0), Blocks.AIR); }
                    case 57 -> popup(mc, "ꜰᴏʀᴛᴜɴᴇ | Copper Ore x3\uE002ᴠᴇɪɴ ᴍɪɴᴇ | 3 Blocks");
                    case 65 -> { note("area"); set(mc, at.above(2), Blocks.AIR); } // Broken by somebody else.
                    case 75 -> { note("someone else"); mine(mc, at.offset(0, 0, 3)); }
                    case 80 -> { note("before refusal"); set(mc, at.offset(0, 0, 3), Blocks.STONE); }
                    case 125 -> { note("refused"); popup(mc, "ʀᴇꜰɪɴᴇ | Granite x1 | +2 Gems | +41.40%"); }
                    case 128 -> popup(mc, "ʀᴇꜰɪɴᴇ | Granite x3 | +6 Gems | +41.40%");
                    case 131 -> { note("refine"); popup(mc, ""); }
                    case 133 -> popup(mc, "ʀᴇꜰɪɴᴇ | Copper Ore x1 | +2 Gems | +41.40%");
                    case 136 -> { note("refine again"); for (int i = 0; i < 3; i++) set(mc, at.offset(1, i, 0), Blocks.GRANITE); }
                    case 138 -> open(mc, new ItemStack(Items.STONE, 64), new ItemStack(Items.STONE, 64), new ItemStack(Items.COPPER_ORE, 64), new ItemStack(Items.COPPER_ORE, 3), paper("Rare Map", "x"));
                    case 142 -> mc.gui.setScreen(null);
                    case 145 -> mine(mc, at.offset(0, 0, 3));
                    case 146 -> mc.level.setBlock(at.offset(0, 0, 3), Blocks.STONE.defaultBlockState(), 3); // Lag: back for a moment.
                    case 160 -> mc.level.setBlock(at.offset(0, 0, 3), Blocks.AIR.defaultBlockState(), 3);
                    case 190 -> { note("lag"); for (int i = 0; i < 3; i++) set(mc, at.offset(1, i, 0), Blocks.AIR); }
                    case 192 -> popup(mc, "ꜱᴄʜᴏʟᴀʀ | +111 XP\uE002ʙʟᴀꜱᴛ | 3 Blocks");
                    case 205 -> { note("blast"); open(mc, new ItemStack(Items.STONE, 64), new ItemStack(Items.STONE, 64), new ItemStack(Items.STONE, 1), new ItemStack(Items.COPPER_ORE, 64), new ItemStack(Items.COPPER_ORE, 3), new ItemStack(Items.GRANITE, 3), paper("Rare Map", "x")); }
                    case 210 -> { note("learned"); mc.gui.setScreen(null); for (int i = 0; i < 3; i++) set(mc, at.offset(1, i, 0), Blocks.GRANITE); set(mc, at.offset(0, 0, 3), Blocks.STONE); }
                    case 218 -> mine(mc, at.offset(0, 0, 3));
                    case 225 -> { for (int i = 0; i < 3; i++) set(mc, at.offset(1, i, 0), Blocks.AIR); popup(mc, ""); }
                    case 227 -> popup(mc, "ʙʟᴀꜱᴛ | 3 Blocks");
                    case 235 -> { note("blast now gives drops"); popup(mc, "ꜰᴏʀᴛᴜɴᴇ | Dirt x5000"); }
                    case 240 -> { note("full"); mbutils.Modules.get("Backpack overlay").onChat("꣱ ꣪  bob: Sold 9000 items for fun"); }
                    case 241 -> { note("chat"); mbutils.Modules.get("Backpack overlay").onChat("ꑕ Sold 9,000 items for ꑛ5,552. (Hover for details)"); }
                    case 242 -> { note("sold"); mc.gui.hud.getBossOverlay().reset(); open(mc, new ItemStack(Items.STONE, 64), new ItemStack(Items.STONE, 64), new ItemStack(Items.COPPER_ORE, 64), new ItemStack(Items.COPPER_ORE, 10),
                            new ItemStack(Items.COAL_BLOCK, 7), new ItemStack(Items.GRANITE, 28), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.RAW_GOLD_BLOCK, 5), new ItemStack(Items.IRON_BLOCK, 13), new ItemStack(Items.GOLD_BLOCK, 1), paper("Rare Map", "x")); }
                    case 246 -> { mc.gui.setScreen(null); System.setProperty("mbutils.backpack", log.toString()); }
                    default -> {}
                }
            } catch (Exception x) { x.printStackTrace(); System.setProperty("mbutils.backpack", log + "failed " + x); tick = 1000; }
        });
        return "started";
    }
}
