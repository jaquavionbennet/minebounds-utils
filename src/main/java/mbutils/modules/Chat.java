package mbutils.modules;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import mbutils.event.ClientTickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;

/**
 * What the chat modules share. The game keeps its chat in two lists, whole messages and the lines on display, and cuts both
 * to 100. They are swapped for lists that keep more, leave out lines of other tabs and color the rest.
 */
final class Chat {
    /** What a message is about. UTILS are this mod's own. NOTICE is shown in every tab but that: the server refusing something. */
    enum Kind { OTHER, GLOBAL, GUILD, PERSONAL, UTILS, NOTICE }

    static final int GUILD_COLOR = 0x7CF5C4, PERSONAL_COLOR = 0xFF9DF2;
    /** OTHER stands for everything here. */
    static final List<Kind> TABS = List.of(Kind.OTHER, Kind.GLOBAL, Kind.GUILD, Kind.PERSONAL, Kind.UTILS);
    private static final int GAME_LIMIT = 100, MESSAGES = 2_000, LINES = 6_000;
    // "GUILD  Name: hi" until 2026-12-20, then the guild's tag in its place. Everyone else's messages have icons before the name.
    private static final Pattern GUILD = Pattern.compile("^[A-Za-z0-9]{1,8}\\s+([\\x21-\\x39\\x3B-\\x7E]{2,20}): "), PRIVATE = Pattern.compile("^<\\s+(?:me »\\s+([^>]+?)|([^>]+?) » me)\\s+> "), FACE = Pattern.compile("\\[([.A-Za-z0-9_]{2,20}) head\\]"),
            // "AURA ꣹ ꣪  Name: hi": a guild's tag if it has one, level, rank, name.
            PLAYER = Pattern.compile("^(?:[A-Za-z0-9]{1,16} )?[^\\x00-\\x7F]{1,3} [^\\x00-\\x7F]{1,3} {1,3}[^:]{2,24}: ");
    private static final String REFUSED = "\uA454", GUILD_CHAT = "Guild chat ";

    private static final Minecraft mc = Minecraft.getInstance();
    static Kind tab = Kind.OTHER;
    private static List<Object> shownAs = List.of();

    private Chat() {}

    /** Called once by the modules, so that the listener belongs to this version of the mod. */
    static void init() {
        MbUtils.listen(ClientTickEvent.Post.class, e -> {
            if (mc.player == null) return;
            Gold.prepare();
            SpacedChat.install(mc);
            install("allMessages", MESSAGES);
            install("trimmedMessages", LINES);
            List<Object> now = List.of(on("Chat history"), on("Chat tabs"), on("Chat colors"), tab);
            if (now.equals(shownAs)) return;
            shownAs = now;
            mc.gui.hud.getChat().rescaleChat(); // Lays out every message again.
        });
    }

    static boolean on(String module) {
        Module m = Modules.get(module);
        return m != null && m.enabled && Modules.allowedHere();
    }

    private static void install(String field, int limit) {
        try {
            Field f = ChatComponent.class.getDeclaredField(field);
            f.setAccessible(true);
            List<?> now = (List<?>) f.get(mc.gui.hud.getChat());
            if (!(now instanceof Log<?>)) f.set(mc.gui.hud.getChat(), new Log<>(now, limit));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * After adding a message, the game drops entries from the back for as long as it counts more than 100. So right after the
     * last line of a message, and only for that one question, this says it has no more than that.
     */
    private static final class Log<E> extends ArrayList<E> {
        private final int limit;
        private boolean honest = true;

        Log(List<? extends E> old, int limit) {
            super(old);
            this.limit = limit;
        }

        @Override
        @SuppressWarnings("unchecked")
        public void addFirst(E e) {
            honest = true;
            if (e instanceof GuiMessage.Line line) {
                Kind kind = kind(line.parent());
                if (shown(kind)) super.addFirst((E) styled(line, kind, isEmpty() ? null : (GuiMessage.Line) get(0)));
                else unscroll(super.size());
            } else {
                super.addFirst(e);
            }
            int most = on("Chat history") ? limit : GAME_LIMIT;
            while (super.size() > most) super.removeLast();
            honest = e instanceof GuiMessage.Line line && !line.endOfEntry();
        }

        @Override
        public int size() {
            if (honest) return super.size();
            honest = true;
            return Math.min(GAME_LIMIT, super.size());
        }
    }

    /** While the player reads older chat, the game scrolls on by a line for each new one. Undone for a line that isn't shown. */
    private static void unscroll(int lines) {
        if (!(mc.gui.hud.getChat() instanceof SpacedChat chat) || !chat.isChatFocused()) return;
        int at = (int) AutoUpgrade.get(ChatComponent.class, chat, "chatScrollbarPos");
        if (at > 0 && at < lines - chat.linesAtTop()) chat.scrollChat(-1); // At the very top, it couldn't scroll on.
    }

    static boolean shown(Kind kind) {
        return tab == Kind.OTHER || kind == tab || kind == Kind.NOTICE && tab != Kind.UTILS || !on("Chat tabs");
    }

    private static Kind kind(GuiMessage m) {
        String text = m.content().getString();
        return m.source() != GuiMessageSource.SYSTEM_CLIENT ? kind(text) : text.startsWith("[MBU] ") ? Kind.UTILS : Kind.NOTICE;
    }

    /** The face in front of a name reads as "[Name head]". */
    private static String words(String text) {
        return AutoUpgrade.visible(text).replaceAll("\\[[^\\s\\]]{2,20} head\\]", "");
    }

    static Kind kind(String text) {
        String s = words(text);
        if (GUILD.matcher(s).find()) return Kind.GUILD;
        if (PRIVATE.matcher(s).find()) return Kind.PERSONAL;
        if (PLAYER.matcher(s).find()) return Kind.GLOBAL;
        return s.startsWith(REFUSED) || guildMode(s) != null ? Kind.NOTICE : Kind.OTHER;
    }

    /** Who a private message is from or to, or null. The name shown can be a nickname, which /msg doesn't know. The face in front of it has the real one. */
    static String partner(Component message) {
        Matcher m = PRIVATE.matcher(words(message.getString()));
        if (!m.find()) return null;
        String[] name = {m.group(1) != null ? m.group(1) : m.group(2)};
        message.visit((style, part) -> {
            if (style.getClickEvent() instanceof ClickEvent.SuggestCommand(String command) && command.startsWith("/msg ")) name[0] = command.substring(5).strip();
            return Optional.empty();
        }, Optional.empty(), Style.EMPTY);
        String[] parts = message.getString().split(" > ", 2);
        Matcher face = FACE.matcher(parts[0]);
        if (face.find()) return face.group(1);
        return name[0].matches("[.A-Za-z0-9_]{2,20}") ? name[0] : null;
    }

    /** True or false if this says that the server's own guild chat mode was switched, otherwise null. */
    static Boolean guildMode(String text) {
        return text.endsWith(GUILD_CHAT + "Enabled") ? Boolean.TRUE : text.endsWith(GUILD_CHAT + "Disabled") ? Boolean.FALSE : null;
    }

    private static String sender(GuiMessage m) {
        Matcher name = GUILD.matcher(words(m.content().getString()));
        return name.find() ? name.group(1) : "";
    }

    /**
     * A bar in front of guild, private and this mod's messages, and their plain text in the same color. Names and icons keep
     * theirs. In the Guild tab, also a bit of room where someone else starts talking.
     */
    private static GuiMessage.Line styled(GuiMessage.Line line, Kind kind, GuiMessage.Line above) {
        GuiMessage p = line.parent();
        boolean apart = tab == Kind.GUILD && above != null && above.parent().content() != p.content() && !sender(p).equals(sender(above.parent())) && on("Chat tabs");
        boolean color = kind == Kind.UTILS || (kind == Kind.GUILD || kind == Kind.PERSONAL) && on("Chat colors");
        GuiMessage.Line styled = color ? colored(line, kind) : line;
        if (!apart) return styled;
        GuiMessage.Line copy = new GuiMessage.Line(styled.parent(), new SpacedChat.Apart(styled.content()), line.endOfEntry());
        keepHead(line, copy);
        return copy;
    }

    private static GuiMessage.Line colored(GuiMessage.Line line, Kind kind) {
        int color = kind == Kind.GUILD ? GUILD_COLOR : kind == Kind.PERSONAL ? PERSONAL_COLOR : Gold.COLOR;
        GuiMessage p = line.parent();
        GuiMessageTag bar = new GuiMessageTag(color, null, Component.literal(kind == Kind.GUILD ? "Guild message" : kind == Kind.PERSONAL ? "Private message" : "MineBounds Utils"), p.tag() == null ? null : p.tag().logTag());
        FormattedCharSequence text = out -> line.content().accept((i, style, c) -> out.accept(i, !plain(style, c) ? style : kind == Kind.UTILS ? Gold.text(style) : style.withColor(color), c));
        GuiMessage.Line copy = new GuiMessage.Line(new GuiMessage(p.addedTime(), p.content(), p.signature(), p.source(), bar), text, line.endOfEntry());
        keepHead(line, copy);
        return copy;
    }

    /** The Chat Heads mod, if installed, keeps the face to draw in the line itself. */
    private static void keepHead(GuiMessage.Line from, GuiMessage.Line to) {
        try {
            Method get = null, set = null;
            for (Method m : GuiMessage.Line.class.getMethods()) {
                if (m.getName().equals("chatheads$getHeadData")) get = m;
                if (m.getName().equals("chatheads$setHeadData")) set = m;
            }
            if (get != null && set != null) set.invoke(to, get.invoke(from));
        } catch (ReflectiveOperationException e) {
            // Another version of it: the message is shown without the face.
        }
    }

    private static boolean plain(Style style, int c) {
        if (c >= 0xA000 || !style.getFont().equals(FontDescription.DEFAULT)) return false;
        TextColor color = style.getColor();
        if (color == null) return true;
        int rgb = color.getValue(), r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 24 && r > 120; // White or light gray.
    }
}
