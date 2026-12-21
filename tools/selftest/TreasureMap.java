import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;

/** Mines a fake map of 1,120 blocks from 500 on, in steps like the server's, with another map taking turns. */
public class TreasureMap {
    static ItemStack map(String id, long started, double done, boolean exact) {
        var s = new ItemStack(Items.PAPER);
        var t = new CompoundTag();
        t.putString("treasure-id", id);
        t.putString("treasure-uuid", "someone");
        t.putLong("treasure-started-at", started);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        var bar = Component.literal(exact ? "ꥫ" : "ꥩ").withColor((int) Math.round(done * 255) << 16 | 0x85A5);
        String pct = Math.round(done * 100) + "%";
        s.set(DataComponents.LORE, new ItemLore(exact ? List.of(Component.literal("ᴍɪɴᴇ ᴄᴏᴀʟ ᴏʀᴇ\uE114" + pct), bar, Component.literal("351\uE1144,479"))
                : List.of(Component.literal(pct + "\uE114ᴍɪɴᴇ ʙʟᴏᴄᴋꜱ\uE114").append(bar), Component.literal("ꥪ"))));
        return s;
    }
    static String shown(Minecraft mc, ItemStack s) {
        var l = s.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).stream().map(Component::getString).toList();
        return l.size() + " " + l.stream().filter(x -> x.contains("blocks") || x.contains("mines") || x.startsWith("C ")).toList();
    }
    static void mine(Minecraft mc, mbutils.Module m, java.lang.reflect.Field mined, String id, long key, int total, int from, int to) throws Exception {
        for (int n = from; n <= to; n++) {
            mined.setInt(m, mined.getInt(m) + 1);
            if (n % 5 == 0) mc.player.getInventory().setItem(id.equals("weathered") ? 20 : 21, map(id, key, n / (double) total, false));
            m.onTick();
        }
    }
    public static Object run(Minecraft mc) throws Exception {
        Path file = Path.of("config/mbutils-treasure.json");
        Files.deleteIfExists(file);
        var type = mbutils.Modules.get("Treasure maps").getClass();
        var list = mbutils.Modules.class.getDeclaredField("modules");
        list.setAccessible(true);
        var before = list.get(null);
        var m = (mbutils.Module) type.getConstructor().newInstance();
        list.set(null, List.of(m));
        // Mine C has coal ore, for the row of mines under "Mine Coal Ore".
        var known = mbutils.modules.MineIntegrity.class.getDeclaredField("blocks");
        known.setAccessible(true);
        var knownBefore = known.get(null);
        known.set(null, new TreeMap<>(Map.of("C", new TreeSet<>(Set.of("coal_ore", "stone")), "D", new TreeSet<>(Set.of("stone")))));
        var mined = type.getDeclaredField("mined");
        mined.setAccessible(true);
        try {
            var mine = map("weathered", 1, 500 / 1120.0, false);
            String r = "new " + shown(mc, mine);
            mine(mc, m, mined, "weathered", 1, 1120, 500, 620);
            mine(mc, m, mined, "luxury", 2, 3000, 100, 900);
            mine(mc, m, mined, "weathered", 1, 1120, 621, 840);
            r += "; half " + shown(mc, map("weathered", 1, 0.5, false)) + "; other " + shown(mc, map("luxury", 2, 0.5, false)) + "; friend " + shown(mc, map("weathered", 3, 0, false));
            r += "; exact " + shown(mc, map("elder", 4, 0.078, true));
            var again = (mbutils.Module) type.getConstructor().newInstance();
            list.set(null, List.of(again));
            return r + "; restarted " + shown(mc, map("weathered", 1, 0.5, false));
        } finally {
            list.set(null, before);
            known.set(null, knownBefore);
            mc.player.getInventory().setItem(20, ItemStack.EMPTY);
            mc.player.getInventory().setItem(21, ItemStack.EMPTY);
            Files.deleteIfExists(file);
        }
    }
}
