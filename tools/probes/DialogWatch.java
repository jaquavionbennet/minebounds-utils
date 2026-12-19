import com.mojang.serialization.JsonOps;
import io.netty.channel.*;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.dialog.Dialog;

/** Read only. Saves each server dialog and each menu click / item use to mbutils/dialogs.log. Run again to detach. */
public class DialogWatch {
    static Path file;
    public static Object run(Minecraft mc) throws Exception {
        file = mc.gameDirectory.toPath().resolve("mbutils/dialogs.log");
        var f = net.minecraft.network.Connection.class.getDeclaredField("channel"); f.setAccessible(true);
        Channel c = (Channel) f.get(mc.getConnection().getConnection());
        if (c.pipeline().get("mbutils_dialogs") != null) { c.pipeline().remove("mbutils_dialogs"); return "detached"; }
        var ops = mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        c.pipeline().addBefore("packet_handler", "mbutils_dialogs", new ChannelDuplexHandler() {
            @Override public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
                if (msg instanceof ClientboundShowDialogPacket p) log("< DIALOG " + Dialog.DIRECT_CODEC.encodeStart(ops, p.dialog().value()).result().map(Object::toString).orElse("?"));
                else if (msg instanceof ClientboundClearDialogPacket) log("< CLEAR");
                else if (msg instanceof ClientboundOpenScreenPacket p) log("< CHEST " + p.getType() + " " + p.getTitle().getString());
                super.channelRead(ctx, msg);
            }
            @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise p) throws Exception {
                String n = msg.getClass().getSimpleName();
                if (n.contains("CustomClickAction") || n.contains("UseItem") || n.contains("PlayerAction") || n.contains("ContainerClick") || n.contains("SwapHand")) log("> " + msg);
                else if (msg instanceof ServerboundPlayerInputPacket i) log("> SNEAK " + i.input().shift());
                super.write(ctx, msg, p);
            }
        });
        return "attached " + file;
    }
    static synchronized void log(String s) throws Exception {
        Files.writeString(file, System.currentTimeMillis() + " " + s + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
