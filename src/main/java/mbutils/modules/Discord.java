package mbutils.modules;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.ByteChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.Slot;

/**
 * "Playing MineBounds" on the player's Discord profile, with their prestige, gems and guild. Talks to the Discord app on
 * this computer, which does the rest. Nothing is started while Discord isn't running.
 */
public final class Discord extends Module {
    /** The application registered with Discord. Its name is the card's title. */
    private static final String APP = System.getProperty("mbutils.discord.app", "1583807644949413980");
    private static final String LINK = "https://github.com/jaquavionbennet/minebounds-utils";
    private static final Path GUILD = FabricLoader.getInstance().getConfigDir().resolve("mbutils-guild.txt");
    private static final Pattern CREATED = Pattern.compile("^[^A-Za-z]*Created ([A-Za-z0-9_ ]{3,20})\\. Invite friends with /guild"),
            LEFT = Pattern.compile("^[^A-Za-z:]*(You (have |were |have been )?(left|kicked|removed)\\b[^:]*|[^:]*\\bdisbanded\\b[^:]*)$", Pattern.CASE_INSENSITIVE);
    /** Discord takes 5 updates in 20 seconds. */
    private static final int UPDATE_MS = 15_000, RETRY_MS = 60_000, GONE_MS = 10_000;

    private String guild = "";
    private int tick;
    private Thread thread;
    private volatile String details;
    private volatile long lastTick;

    public Discord() {
        super("Discord status", "Shows MineBounds on your Discord profile, with your prestige, gems and guild. Open /guild once so it knows yours.", false);
        try {
            if (Files.exists(GUILD)) guild = Files.readString(GUILD).strip();
        } catch (IOException e) {
            MbUtils.LOG.error("Could not read {}", GUILD, e);
        }
    }

    @Override
    public void onTick() {
        lastTick = System.currentTimeMillis();
        if (tick++ % 20 != 0) return;
        String gems = AutoUpgrade.shown(0);
        if (gems == null) return; // The HUD isn't there yet.
        details = "Prestige " + BuildStats.prestige() + " | Gems: " + gems + " | " + (guild.isEmpty() ? "No Guild" : guild);
        if (thread == null || !thread.isAlive()) {
            thread = new Thread(this::run, "mbutils-discord");
            thread.setDaemon(true);
            thread.start();
        }
    }

    /** In /guild, the item named after the player's guild says their rank in it. */
    @Override
    public void onMenu(AbstractContainerScreen<?> screen, String title) {
        for (Slot slot : screen.getMenu().slots) {
            var lore = slot.getItem().get(DataComponents.LORE);
            if (lore != null && lore.lines().stream().anyMatch(l -> BuildStats.normal(l.getString()).startsWith("Your Rank"))) {
                guild(slot.getItem().getHoverName().getString());
                return;
            }
        }
    }

    @Override
    public void onChat(String text) {
        Matcher created = CREATED.matcher(text);
        if (created.find()) guild(created.group(1));
        // ponytail: the server's words for leaving are a guess. If they're others, the name stays until the player opens the next guild's menu.
        else if (LEFT.matcher(text).find()) guild("");
        else if (guild.isEmpty()) {
            // "AURA ꣹ ꣪  Name: hi": a guild can buy a tag, shown in front of its members' messages.
            Matcher tag = Pattern.compile("^([A-Za-z0-9]{1,16}) [^A-Za-z0-9:]+ " + Pattern.quote(mc.player.getScoreboardName()) + ": .*", Pattern.DOTALL).matcher(text);
            if (tag.matches()) guild(tag.group(1));
        }
    }

    /** The player's guild as far as it's known, or "". */
    static String guild() {
        return Modules.get("Discord status") instanceof Discord d ? d.guild : "";
    }

    private void guild(String name) {
        name = name.replaceAll("[^A-Za-z0-9_ ]", "").strip();
        if (name.equals(guild)) return;
        guild = name;
        try {
            Files.writeString(GUILD, guild);
        } catch (IOException e) {
            MbUtils.LOG.error("Could not save {}", GUILD, e);
        }
    }

    /** Until the player leaves the server, or the module is switched off or replaced. Closing the connection removes the card. */
    private void run() {
        while (here()) {
            try (ByteChannel discord = connect()) {
                JsonObject hello = new JsonObject();
                hello.addProperty("v", 1);
                hello.addProperty("client_id", APP);
                ask(discord, 0, hello);
                long next = 0;
                while (here()) {
                    // Also when nothing changed: Discord drops this game's card when an older connection from it closes, as after an update.
                    if (System.currentTimeMillis() >= next) {
                        ask(discord, 1, activity(details));
                        next = System.currentTimeMillis() + UPDATE_MS;
                    }
                    Thread.sleep(500);
                }
            } catch (IOException | RuntimeException e) {
                MbUtils.LOG.debug("Discord: {}", e.toString());
                for (long until = System.currentTimeMillis() + RETRY_MS; here() && System.currentTimeMillis() < until; ) if (!pause()) return;
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static boolean pause() {
        try {
            Thread.sleep(500);
            return true;
        } catch (InterruptedException e) {
            return false;
        }
    }

    private boolean here() {
        return System.currentTimeMillis() - lastTick < GONE_MS;
    }

    private static JsonObject activity(String details) {
        JsonObject button = new JsonObject(), activity = new JsonObject(), args = new JsonObject(), o = new JsonObject();
        button.addProperty("label", "Get MineBounds Utils");
        button.addProperty("url", LINK);
        JsonArray buttons = new JsonArray();
        buttons.add(button);
        activity.addProperty("details", details);
        activity.addProperty("state", "Using MineBounds Utils");
        activity.add("buttons", buttons);
        args.addProperty("pid", ProcessHandle.current().pid());
        args.add("activity", activity);
        o.addProperty("cmd", "SET_ACTIVITY");
        o.add("args", args);
        o.addProperty("nonce", UUID.randomUUID().toString());
        return o;
    }

    private static ByteChannel connect() throws IOException {
        String test = System.getProperty("mbutils.discord.socket");
        if (test != null) return SocketChannel.open(UnixDomainSocketAddress.of(test));
        if (MbUtils.DEV) throw new IOException("the test game stays off the developer's profile");
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        List<String> folders = new ArrayList<>();
        if (windows) folders.add("\\\\.\\pipe\\");
        else for (String name : new String[] {"XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"}) {
            String folder = System.getenv(name);
            if (folder != null) for (String in : new String[] {"", "app/com.discordapp.Discord/", "snap.discord/"}) folders.add(folder + "/" + in);
        }
        if (!windows) folders.add("/tmp/");
        for (String folder : folders) {
            for (int i = 0; i < 10; i++) {
                try {
                    String path = folder + "discord-ipc-" + i;
                    return windows ? new RandomAccessFile(path, "rw").getChannel() : SocketChannel.open(UnixDomainSocketAddress.of(path));
                } catch (IOException e) {
                    // Not this one.
                }
            }
        }
        throw new IOException("not running");
    }

    /** Sends a message and waits for the answer: kind, length, JSON. */
    private static void ask(ByteChannel discord, int kind, JsonObject message) throws IOException {
        byte[] text = message.toString().getBytes(StandardCharsets.UTF_8);
        ByteBuffer out = ByteBuffer.allocate(8 + text.length).order(ByteOrder.LITTLE_ENDIAN).putInt(kind).putInt(text.length).put(text).flip();
        while (out.hasRemaining()) discord.write(out);
        ByteBuffer head = read(discord, 8);
        int got = head.getInt(), length = head.getInt();
        if (length < 0 || length > 1 << 20) throw new IOException("bad answer");
        String answer = StandardCharsets.UTF_8.decode(read(discord, length)).toString();
        if (got != 1 || !(JsonParser.parseString(answer) instanceof JsonObject o) || o.has("evt") && o.get("evt").toString().equals("\"ERROR\"")) throw new IOException("refused: " + answer);
    }

    private static ByteBuffer read(ByteChannel from, int length) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
        while (b.hasRemaining()) if (from.read(b) < 0) throw new IOException("closed");
        return b.flip();
    }
}
