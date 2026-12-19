import java.net.*;
import java.nio.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import net.minecraft.client.Minecraft;

/** Listens the way the Discord app does, and keeps what it's sent in a system property. Takes effect on the next reload. */
public class FakeDiscord {
    static void read(SocketChannel c, ByteBuffer b) throws Exception { while (b.hasRemaining()) if (c.read(b) < 0) throw new java.io.EOFException(); b.flip(); }
    public static Object run(Minecraft mc) throws Exception {
        Path socket = Files.createTempDirectory("mb").resolve("d");
        var server = ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(UnixDomainSocketAddress.of(socket));
        System.setProperty("mbutils.discord.socket", socket.toString());
        System.setProperty("mbutils.discord.app", "123");
        System.setProperty("mbutils.discord.got", "");
        Thread t = new Thread(() -> {
            String got = "";
            try (var c = server.accept()) {
                while (true) {
                    ByteBuffer head = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
                    read(c, head);
                    int kind = head.getInt();
                    ByteBuffer body = ByteBuffer.allocate(head.getInt());
                    read(c, body);
                    System.setProperty("mbutils.discord.got", got += kind + " " + StandardCharsets.UTF_8.decode(body) + "\n");
                    byte[] ok = "{\"evt\":null}".getBytes();
                    c.write(ByteBuffer.allocate(8 + ok.length).order(ByteOrder.LITTLE_ENDIAN).putInt(1).putInt(ok.length).put(ok).flip());
                }
            } catch (Exception e) {
                System.setProperty("mbutils.discord.got", got + "closed");
            }
        });
        t.setDaemon(true);
        t.start();
        return "ok";
    }
}
