import io.netty.channel.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Read-only timeline of what happens around /worldmap: screens, post effects, packets per second and the odd ones in full. */
public class MapWatch {
    static final ConcurrentLinkedQueue<String> Q = new ConcurrentLinkedQueue<>();
    static Map<String, int[]> counts = new TreeMap<>();
    static String last = "";
    static int tick;
    static boolean mapOn;

    public static Object run(Minecraft mc) throws Exception {
        Path f = mc.gameDirectory.toPath().resolve("mbutils/map.log");
        var out = new PrintWriter(Files.newBufferedWriter(f), false);
        var chan = net.minecraft.network.Connection.class.getDeclaredField("channel"); chan.setAccessible(true);
        Channel c = (Channel) chan.get(mc.getConnection().getConnection());
        if (c.pipeline().get("mbutils_watch") != null) c.pipeline().remove("mbutils_watch");
        c.pipeline().addBefore("packet_handler", "mbutils_watch", new ChannelDuplexHandler() {
            @Override public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception { note("<", msg); super.channelRead(ctx, msg); }
            @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise p) throws Exception { note(">", msg); super.write(ctx, msg, p); }
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
            if (mc.player == null) return;
            String now = "screen=" + (mc.gui.screen() == null ? null : mc.gui.screen().getClass().getSimpleName()) + " post=" + mc.player.getActivePostEffects()
                    + " camera=" + (mc.getCameraEntity() == mc.player ? "self" : mc.getCameraEntity()) + " vehicle=" + (mc.player.getVehicle() == null ? null : mc.player.getVehicle().getType().toShortString() + "#" + mc.player.getVehicle().getId());
            mapOn = now.contains("worldmap");
            if (!now.equals(last)) { out.println(System.currentTimeMillis() + " STATE " + now); last = now; }
            for (String s; (s = Q.poll()) != null; ) out.println(s);
            if (++tick % 20 == 0) {
                synchronized (counts) {
                    StringBuilder b = new StringBuilder(System.currentTimeMillis() + " RATE");
                    counts.forEach((k, v) -> b.append(" ").append(k).append("=").append(v[0]));
                    out.println(b); counts.clear();
                }
                out.flush();
            }
        });
        return f.toString();
    }

    static void note(String dir, Object msg) {
        String n = dir + msg.getClass().getSimpleName().replace("Clientbound", "").replace("Serverbound", "").replace("Packet", "");
        synchronized (counts) { counts.computeIfAbsent(n, k -> new int[1])[0]++; }
        if (msg instanceof ClientboundBundlePacket b) { for (Packet<?> p : b.subPackets()) note(dir + "+", p); return; }
        boolean full = n.contains("Command") || n.contains("PostEffect") || n.contains("Dialog") || n.contains("ClickAction") || n.contains("Camera") || n.contains("SetPassengers")
                || n.contains("Title") || n.contains("ActionBar") || mapOn && (n.contains("AddEntity") || n.contains("SetEntityData") || n.contains("PlayerInput") || n.contains("SetEquipment") || n.contains("ContainerSet") || n.contains("CustomPayload"));
        if (full && Q.size() < 20000) {
            String s;
            try { s = msg instanceof ClientboundSetEntityDataPacket d ? "id=" + d.id() + " " + d.packedItems() : msg.toString(); } catch (RuntimeException e) { s = "?"; }
            if (msg instanceof ServerboundChatCommandPacket cc) s = cc.command().startsWith("worldmap") ? cc.command() : "(other command)";
            if (n.contains("Suggestion")) return;
            Q.add(System.currentTimeMillis() + " " + n + " " + (s.length() > 6000 ? s.substring(0, 6000) + "...(" + s.length() + ")" : s));
        }
    }
}
