package mbutils.modules;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import org.joml.Matrix3x2f;

/**
 * The game's chat with a bit of room above every line that is marked as Apart. It takes the place of the game's own, with its
 * messages, so that this also works in a version patched in while playing. The game still works out where everything goes; what
 * is above such a line is then drawn, and clicked, a bit higher.
 */
final class SpacedChat extends ChatComponent {
    private static final int GAP = 4;
    private static final Field CHAT, LINES, POSITION;
    private static final Method DRAW;
    private static final Constructor<?> HUD, OPEN, CLICKS;

    static {
        try {
            CHAT = Hud.class.getDeclaredField("chat");
            LINES = ChatComponent.class.getDeclaredField("trimmedMessages");
            POSITION = ChatComponent.class.getDeclaredField("chatScrollbarPos");
            DRAW = ChatComponent.class.getDeclaredMethod("extractRenderState", ChatGraphicsAccess.class, int.class, int.class, DisplayMode.class);
            String in = ChatComponent.class.getName() + "$";
            ClassLoader game = ChatComponent.class.getClassLoader();
            HUD = Class.forName(in + "DrawingBackgroundGraphicsAccess", true, game).getDeclaredConstructor(GuiGraphicsExtractor.class);
            OPEN = Class.forName(in + "DrawingFocusedGraphicsAccess", true, game).getDeclaredConstructor(GuiGraphicsExtractor.class, Font.class, int.class, int.class, boolean.class);
            CLICKS = Class.forName(in + "ClickableTextOnlyGraphicsAccess", true, game).getDeclaredConstructor(ActiveTextCollector.class);
            for (var a : List.of(CHAT, LINES, POSITION, DRAW, HUD, OPEN, CLICKS)) a.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A line of text with room above it. */
    record Apart(FormattedCharSequence line) implements FormattedCharSequence {
        @Override
        public boolean accept(FormattedCharSink out) {
            return line.accept(out);
        }
    }

    private final Minecraft mc;
    private boolean scrolling;

    private SpacedChat(Minecraft mc) {
        super(mc);
        this.mc = mc;
    }

    static void install(Minecraft mc) {
        ChatComponent old = mc.gui.hud.getChat();
        if (old instanceof SpacedChat) return;
        try {
            SpacedChat chat = new SpacedChat(mc);
            for (Field f : ChatComponent.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                f.set(chat, f.get(old));
            }
            CHAT.set(mc.gui.hud, chat);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private List<GuiMessage.Line> lines() {
        try {
            return (List<GuiMessage.Line>) LINES.get(this);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private int position() {
        try {
            return POSITION.getInt(this);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private int lineHeight() {
        return (int) (9.0 * (mc.options.chatLineSpacing().get() + 1.0));
    }

    /** How many lines have room, starting with this one and going up to older or down to newer ones. */
    private int fit(int from, boolean up) {
        List<GuiMessage.Line> lines = lines();
        int height = lineHeight(), room = super.getLinesPerPage() * height, n = 0, size = lines.size();
        for (int i = from; i >= 0 && i < size; i += up ? 1 : -1) {
            // The room is above the newer of two lines.
            room -= height + (n > 0 && lines.get(up ? i - 1 : i).content() instanceof Apart ? GAP : 0);
            if (room < 0) return n;
            n++;
        }
        return n + room / height;
    }

    /** How many lines are on display once scrolled all the way up. */
    int linesAtTop() {
        return fit(lines().size() - 1, false);
    }

    @Override
    public int getLinesPerPage() {
        return scrolling ? linesAtTop() : fit(position(), true);
    }

    @Override
    public void scrollChat(int dir) {
        scrolling = true;
        try {
            super.scrollChat(dir);
        } finally {
            scrolling = false;
        }
    }

    /** For each line on display, how much higher than usual it goes, and once more for what is above them all. Null if nothing moves. */
    private int[] shifts() {
        List<GuiMessage.Line> lines = lines();
        int at = position(), n = Math.min(lines.size() - at, getLinesPerPage());
        if (n < 2) return null;
        int[] up = new int[n + 1];
        for (int i = 1; i < n; i++) up[i] = up[i - 1] + (lines.get(at + i - 1).content() instanceof Apart ? GAP : 0);
        up[n] = up[n - 1];
        return up[n] == 0 ? null : up;
    }

    private void draw(ChatGraphicsAccess to, int[] up, int screenHeight, int ticks, DisplayMode mode) throws ReflectiveOperationException {
        DRAW.invoke(this, new Shifted(to, (int) Math.floor((screenHeight - 40) / Minecraft.getInstance().options.chatScale().get().floatValue()), lineHeight(), up), screenHeight, ticks, mode);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, Font font, int ticks, DisplayMode mode, boolean cursor) {
        int[] up = shifts();
        if (up == null) {
            super.extractRenderState(g, font, ticks, mode, cursor);
            return;
        }
        g.pose().pushMatrix();
        try {
            draw((ChatGraphicsAccess) (mode.foreground ? OPEN.newInstance(g, font, g.mouseX(), g.mouseY(), cursor) : HUD.newInstance(g)), up, g.guiHeight(), ticks, mode);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        } finally {
            g.pose().popMatrix();
        }
    }

    @Override
    public void captureClickableText(ActiveTextCollector to, int screenHeight, int ticks, DisplayMode mode) {
        int[] up = shifts();
        if (up == null) {
            super.captureClickableText(to, screenHeight, ticks, mode);
            return;
        }
        try {
            draw((ChatGraphicsAccess) CLICKS.newInstance(to), up, screenHeight, ticks, mode);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Works out which line something belongs to from its height, and moves it along with that line. */
    private record Shifted(ChatGraphicsAccess to, int bottom, int height, int[] up) implements ChatGraphicsAccess {
        private int line(int lineBottom) {
            return Math.floorDiv(bottom - lineBottom, height);
        }

        private int by(int line) {
            return line < 0 ? 0 : up[Math.min(line, up.length - 1)];
        }

        @Override
        public void updatePose(Consumer<Matrix3x2f> updater) {
            to.updatePose(updater);
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int color) {
            int line = x0 > 0 ? -1 : line(y1); // The scroll bar, right of the text, stays.
            // The background goes on behind the room above a line.
            to.fill(x0, y0 - (line < 0 ? 0 : by(line + 1)), x1, y1 - by(line), color);
        }

        @Override
        public boolean handleMessage(int top, float opacity, FormattedCharSequence message) {
            return to.handleMessage(top - by(line(top + 1)), opacity, message);
        }

        @Override
        public void handleTag(int x0, int y0, int x1, int y1, float opacity, GuiMessageTag tag) {
            int by = by(line(y1));
            to.handleTag(x0, y0 - by, x1, y1 - by, opacity, tag);
        }

        @Override
        public void handleTagIcon(int left, int iconBottom, boolean visible, GuiMessageTag tag, GuiMessageTag.Icon icon) {
            to.handleTagIcon(left, iconBottom - by(line(iconBottom - 8)), visible, tag, icon);
        }
    }
}
