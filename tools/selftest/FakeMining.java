import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Mines six blocks with an enchanted pickaxe while the HUD shows gains the way MineBounds does, sells, and lets the report go out. */
public class FakeMining {
    static final ServerBossEvent hud = new ServerBossEvent(UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);
    static int tick;
    static Object get(Object o, String n) throws Exception { Field f = o.getClass().getDeclaredField(n); f.setAccessible(true); return f.get(o); }
    static void show(Minecraft mc, String gems, String... lines) {
        MutableComponent name = Component.literal("1\uE0011\uE001-\uE001I\uE001");
        for (String s : new String[] {gems, "244", "0"}) name.append(Component.literal(s).withStyle(x -> x.withFont(new FontDescription.Resource(Identifier.parse("minebounds:hud_text_plain_h6_am611500")))));
        for (String s : lines) name.append(Component.literal("\uE001" + s.replace("_", "\u200A") + "\uE001"));
        hud.setName(name);
        mc.gui.hud.getBossOverlay().update(ClientboundBossEventPacket.createUpdateNamePacket(hud));
    }
    public static Object run(Minecraft mc) throws Exception {
        var m = mbutils.Modules.get("Build stats");
        BlockPos at = mc.player.blockPosition().offset(2, 0, 2);
        mc.gui.hud.getBossOverlay().reset();
        mc.gui.hud.getBossOverlay().update(ClientboundBossEventPacket.createAddPacket(hud));
        ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
        pick.set(DataComponents.CUSTOM_NAME, Component.literal("\uE001Scrap Pickaxe"));
        pick.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("\uE001\uA527"), Component.literal("Arc 14"), Component.literal("Magnetic X"), Component.literal("→ ꔇ + ꔈ ᴛᴏ ᴍᴀɴᴀɢᴇ"))));
        List<ItemStack> menu = new ArrayList<>(); // Like /boosters, with a shards booster running.
        for (String[] s : new String[][] {{"ꜱᴇʟʟ ʙᴏɴᴜꜱ", "1x"}, {"ꜱʜᴀʀᴅꜱ ʙᴏɴᴜꜱ", "1.5x"}, {"ᴄᴏᴍʙᴀᴛ ᴇxᴘᴇʀɪᴇɴᴄᴇ ʙᴏɴᴜꜱ", "2x"}}) {
            ItemStack bottle = new ItemStack(Items.HONEY_BOTTLE);
            bottle.set(DataComponents.CUSTOM_NAME, Component.literal(s[0]));
            bottle.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Earn more"), Component.literal("ᴇꜰꜰᴇᴄᴛɪᴠᴇ:" + s[1]))));
            menu.add(bottle);
        }
        var read = m.getClass().getDeclaredMethod("readBoosters", List.class); read.setAccessible(true);
        read.invoke(null, menu);
        read.invoke(null, List.of(pick)); // Another menu changes nothing.
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            for (int i = 0; i < 6; i++) server.overworld().setBlockAndUpdate(at.offset(i % 3, i / 3, 0), Blocks.STONE.defaultBlockState());
            server.getPlayerList().getPlayers().getFirst().getInventory().setItem(mc.player.getInventory().getSelectedSlot(), pick);
        });
        Object settings = get(m, "settings");
        Field share = settings.getClass().getDeclaredField("share"); share.setAccessible(true); share.setBoolean(settings, true);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, e -> {
            try {
                int t = tick++;
                if (t >= 20 && t < 80 && t % 10 == 0) mc.gameMode.startDestroyBlock(at.offset((t / 10 - 2) % 3, (t / 10 - 2) / 3, 0), Direction.UP);
                switch (t) {
                    case 10 -> show(mc, "32.3K", "+99_XP"); // Not mining yet.
                    case 15 -> show(mc, "32.3K");
                    case 24 -> show(mc, "32.3K", "+10_XP");
                    case 34 -> show(mc, "32.3K", "Specimen Case | +1_XP Earned", "+10_XP", "+11_XP");
                    case 40 -> show(mc, "32.3K", "Specimen Case | +1_XP Earned", "+11_XP"); // The oldest goes.
                    case 44 -> show(mc, "32.3K", "Specimen Case | +3_XP Earned", "Specimen Case | +7_XP Stored", "+11_XP", "+12_XP", "+12_XP");
                    case 54 -> show(mc, "32.3K", "ʀᴇꜰɪɴᴇ | Granite x9 | +18_Gems | +41.40%", "+316_Shards", "+12_XP", "+12_XP", "+10_XP");
                    case 60 -> show(mc, "32.3K", "4%", "ʀᴇꜰɪɴᴇ | Granite x9 | +18_Gems | +41.40%", "+316_Shards", "+12_XP", "+12_XP", "+10_XP");
                    case 64 -> show(mc, "32.3K", "4%", "ʀᴇꜰɪɴᴇ | Granite x12 | +24_Gems | +41.40%", "+316_Shards", "+10_XP");
                    case 68 -> show(mc, "32.3K", "4.2%", "ʀᴇꜰɪɴᴇ | Granite x12 | +24_Gems | +41.40%", "+316_Shards", "+10_XP"); // One goes as the same comes in.
                    case 80 -> { show(mc, "38.6K"); m.onChat("\uE001 Sold 580 items for ꑛ6,310. (Hover for details)"); }
                    case 90 -> { Object run = get(m, "run"); Field secs = run.getClass().getDeclaredField("secs"); secs.setAccessible(true); System.setProperty("mbutils.mined", "" + secs.getDouble(run)); secs.setDouble(run, 300); }
                }
            } catch (Exception x) { x.printStackTrace(); }
        });
        return "ok";
    }
}
