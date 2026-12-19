import io.netty.channel.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Read only: own breaks, blocks near the player turning to air, HUD popup lines, entities spawning near, and opened menus. Run again to stop. */
public class MineWatch {
    static Path file;
    static java.util.function.Consumer<ClientTickEvent.Post> tick;
    static String hud = "", menu = "";
    static final StringBuffer O = new StringBuffer();
    static int n;
    public static Object run(Minecraft mc) throws Exception {
        file = mc.gameDirectory.toPath().resolve("mbutils/mine.log");
        var f = net.minecraft.network.Connection.class.getDeclaredField("channel"); f.setAccessible(true);
        Channel c = (Channel) f.get(mc.getConnection().getConnection());
        if (c.pipeline().get("mbutils_mine") != null) {
            c.pipeline().remove("mbutils_mine");
            return "stopped (the tick part ends with it)";
        }
        c.pipeline().addBefore("packet_handler", "mbutils_mine", new ChannelDuplexHandler() {
            @Override public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception { try { see(mc, msg); } catch (Exception e) { log("ERR " + e); } super.channelRead(ctx, msg); }
            @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise p) throws Exception {
                if (msg instanceof ServerboundPlayerActionPacket a && a.getAction() == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK) log("BREAK " + a.getPos().toShortString() + " me " + String.format("%.2f %.2f %.2f", mc.player.getX(), mc.player.getY(), mc.player.getZ()));
                super.write(ctx, msg, p);
            }
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, tick = e -> {
            if (c.pipeline().get("mbutils_mine") == null || mc.player == null) { NeoForge.EVENT_BUS.unregister(tick); flush(); return; }
            StringBuilder h = new StringBuilder();
            try {
                var ev = net.minecraft.client.gui.components.BossHealthOverlay.class.getDeclaredField("events"); ev.setAccessible(true);
                for (Object b : ((Map<?, ?>) ev.get(mc.gui.hud.getBossOverlay())).values()) {
                    String s = ((net.minecraft.world.BossEvent) b).getName().getString().replaceAll("[\\uE000-\\uF8FF]+", "~").replaceAll("[\\x{F0000}-\\x{10FFFF}]", "^");
                    if (s.contains("XP") || s.contains("|")) h.append(s);
                }
            } catch (Exception x) { h.append(x); }
            if (!h.toString().equals(hud)) log("HUD " + (hud = h.toString()));
            var m = mc.player.containerMenu;
            if (m.containerId != 0) {
                StringBuilder s = new StringBuilder();
                for (int i = 0; i < Math.min(54, m.slots.size() - 36); i++) { var st = m.getSlot(i).getItem(); if (!st.isEmpty() && !st.has(DataComponents.CUSTOM_DATA) | !st.toString().contains("paper")) if (!st.isEmpty() && !st.toString().contains("paper")) s.append(i).append(":").append(st).append(" "); }
                if (!s.toString().equals(menu)) log("MENU " + m.containerId + " " + (menu = s.toString()));
            } else if (!menu.isEmpty()) { menu = ""; log("MENU closed"); }
            if (++n % 40 == 0) flush();
        });
        return "on";
    }
    static void flush() {
        String s; synchronized (O) { s = O.toString(); O.setLength(0); }
        try { Files.writeString(file, s, StandardOpenOption.CREATE, StandardOpenOption.APPEND); } catch (Exception e) {}
    }
    static void log(String s) { O.append(System.currentTimeMillis() % 10000000).append(" ").append(s).append("\n"); }
    static void see(Minecraft mc, Object msg) {
        if (msg instanceof ClientboundBundlePacket b) { for (Packet<?> p : b.subPackets()) see(mc, p); return; }
        var me = mc.player; if (me == null) return;
        if (msg instanceof ClientboundBlockUpdatePacket b && b.getPos().distToCenterSqr(me.position()) < 144) log("BLOCK " + b.getPos().toShortString() + " " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(b.getPos()).getBlock()).getPath() + " -> " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b.getBlockState().getBlock()).getPath());
        else if (msg instanceof ClientboundSectionBlocksUpdatePacket s) s.runUpdates((p, st) -> { if (p.distToCenterSqr(me.position()) < 144) log("BLOCKS " + p.toShortString() + " " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(p).getBlock()).getPath() + " -> " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath()); });
        else if (msg instanceof ClientboundAddEntityPacket a && me.distanceToSqr(a.getX(), a.getY(), a.getZ()) < 200) log("SPAWN " + EntityType.getKey(a.getType()).getPath() + " #" + a.getId() + " " + String.format("%.1f,%.1f,%.1f", a.getX(), a.getY(), a.getZ()));
        else if (msg instanceof ClientboundTakeItemEntityPacket t) { if (t.playerId() == me.getId()) log("TAKE #" + t.itemId() + " " + t.amount()); }
        else if (msg instanceof ClientboundRemoveEntitiesPacket r) log("REMOVE " + r);
        else if (msg instanceof ClientboundSetEntityDataPacket d) { for (var v : d.packedItems()) if (v.value() instanceof net.minecraft.world.item.ItemStack i && !i.isEmpty()) log("ITEM #" + d.id() + " " + i); else if (v.value() instanceof net.minecraft.network.chat.Component t && t.getString().length() < 60) log("TEXT #" + d.id() + " " + t.getString()); }
    }
}
