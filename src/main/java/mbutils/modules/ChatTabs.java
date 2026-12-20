package mbutils.modules;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import mbutils.modules.Chat.Kind;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientChatEvent;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** All, Global, Guild, Personal and Utils above the chat box. The chosen one decides what is shown and where a message goes. */
public final class ChatTabs extends Module {
    private static final int MAX = 256;
    private static final String MODE = "chat tabs: guild chat mode";

    private final Map<Kind, Integer> unread = new EnumMap<>(Kind.class);
    /** Who the player has written with, latest first. */
    private final List<String> partners = new ArrayList<>();
    /** Who the Personal tab writes to. Never changes by itself while the chat is open, so that nothing goes to the wrong person. */
    private String to;

    public ChatTabs() {
        super("Chat tabs", "All, Global, Guild, Personal and Utils tabs above the chat box. You see and write only what belongs to the chosen tab. Ctrl+Tab switches.", false);
        MbUtils.listen(ScreenEvent.Init.Post.class, e -> {
            if (!(e.getScreen() instanceof ChatScreen screen) || !active()) return;
            EditBox box = box(screen);
            if (box == null) return;
            if (to == null || box.getValue().isBlank()) to = partners.isEmpty() ? null : partners.getFirst();
            int x = 2, y = screen.height - 28;
            for (Kind k : Chat.TABS) {
                e.addListener(new Tab(x, y, 52, () -> label(k), () -> Chat.tab == k, color(k), () -> choose(k, box)));
                x += 54;
            }
            e.addListener(new Tab(x, y, 110, () -> Chat.tab != Kind.PERSONAL ? "" : to == null ? "Nobody yet" : "To " + to + (partners.size() > 1 ? " >" : ""), () -> false, color(Kind.PERSONAL), () -> {
                if (partners.size() > 1) to = partners.get((partners.indexOf(to) + 1) % partners.size());
                choose(Kind.PERSONAL, box);
            }));
            choose(Chat.tab, box);
        });
        MbUtils.listen(ScreenEvent.KeyPressed.Pre.class, e -> {
            if (!(e.getScreen() instanceof ChatScreen screen) || !active() || e.getKeyEvent().key() != InputConstants.KEY_TAB || !e.getKeyEvent().hasControlDown()) return;
            int n = Chat.TABS.size(), by = e.getKeyEvent().hasShiftDown() ? n - 1 : 1;
            choose(Chat.TABS.get((Chat.TABS.indexOf(Chat.tab) + by) % n), box(screen));
            e.setCanceled(true);
        });
        MbUtils.listen(ClientChatEvent.class, e -> {
            if (!(mc.gui.screen() instanceof ChatScreen) || !active()) return;
            switch (Chat.tab) {
                case GUILD -> {
                    e.setCanceled(true);
                    mc.player.connection.sendCommand("gc " + e.getMessage());
                }
                case PERSONAL -> {
                    e.setCanceled(true);
                    if (to == null) refuse("Nobody to write to yet. Start with /msg and a name.");
                    else mc.player.connection.sendCommand("msg " + to + " " + e.getMessage());
                }
                case GLOBAL -> {
                    if (!Boolean.TRUE.equals(MbUtils.KEEP.get(MODE))) return;
                    e.setCanceled(true);
                    refuse("Not sent: the server's guild chat mode is on, so only your guild would get it. Switch it off in /guild first.");
                }
                case UTILS -> {
                    e.setCanceled(true);
                    refuse("Not sent: the Utils tab is only for reading.");
                }
                default -> {}
            }
        });
        MbUtils.listen(ClientChatReceivedEvent.System.class, e -> {
            if (!e.isOverlay()) received(e.getMessage());
        });
        MbUtils.listen(ClientChatReceivedEvent.Player.class, e -> received(e.getMessage()));
    }

    private boolean active() {
        return Modules.get(name) == this && Chat.on(name);
    }

    /** Also while the tabs are off, so that they're right once they're on. */
    private void received(Component message) {
        if (!Modules.allowedHere() || Modules.get(name) != this) return;
        String text = message.getString();
        Boolean mode = Chat.guildMode(text);
        if (mode != null) MbUtils.KEEP.put(MODE, mode);
        Kind kind = Chat.kind(text);
        String who = kind == Kind.PERSONAL ? Chat.partner(message) : null;
        if (who != null) {
            partners.remove(who);
            partners.addFirst(who);
        }
        if (!Chat.shown(kind)) unread.merge(kind, 1, Integer::sum);
    }

    /** Above the hotbar, because the chosen tab doesn't show this mod's messages. */
    private static void refuse(String why) {
        mc.gui.hud.setOverlayMessage(Component.literal(why).withColor(Gold.COLOR), false);
    }

    private static int color(Kind k) {
        return k == Kind.GUILD ? Chat.GUILD_COLOR : k == Kind.PERSONAL ? Chat.PERSONAL_COLOR : k == Kind.UTILS ? Gold.COLOR : 0xFFFFFF;
    }

    private String label(Kind k) {
        int n = k == Kind.GUILD || k == Kind.PERSONAL ? unread.getOrDefault(k, 0) : 0;
        String name = k == Kind.OTHER ? "All" : k.name().charAt(0) + k.name().substring(1).toLowerCase(java.util.Locale.ROOT);
        return name + (n == 0 ? "" : n > 9 ? " 9+" : " " + n);
    }

    private void choose(Kind k, EditBox box) {
        Chat.tab = k;
        if (k == Kind.OTHER) unread.clear();
        else unread.remove(k);
        if (to == null && !partners.isEmpty()) to = partners.getFirst();
        // The server's limit is for the whole command.
        box.setMaxLength(k == Kind.GUILD ? MAX - 3 : k == Kind.PERSONAL && to != null ? MAX - 5 - to.length() : MAX);
        box.setHint(Component.literal(switch (k) {
            case GUILD -> "Message your guild";
            case PERSONAL -> to == null ? "Start with /msg and a name" : "Message " + to;
            case GLOBAL -> "Message everyone";
            case UTILS -> "Only commands here";
            default -> "";
        }).withColor(k == Kind.GLOBAL ? 0xAAAAAA : color(k)));
    }

    private static EditBox box(ChatScreen screen) {
        return screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElse(null);
    }

    /** A flat button that never takes the keyboard away from the chat box. Not there while its label is empty. */
    private static final class Tab extends AbstractWidget {
        private final Supplier<String> label;
        private final BooleanSupplier chosen;
        private final int color;
        private final Runnable press;

        Tab(int x, int y, int width, Supplier<String> label, BooleanSupplier chosen, int color, Runnable press) {
            super(x, y, width, 12, Component.literal(label.get()));
            this.label = label;
            this.chosen = chosen;
            this.color = 0xFF000000 | color;
            this.press = press;
        }

        @Override
        public Component getMessage() {
            return Component.literal(label.get());
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
            String text = mc.font.plainSubstrByWidth(label.get(), width - 4);
            if (text.isEmpty()) return;
            boolean on = chosen.getAsBoolean();
            g.fill(getX(), getY(), getRight(), getBottom(), on ? 0xE0404040 : isHovered() ? 0xC0303030 : 0x90000000);
            if (on) g.fill(getX(), getBottom() - 1, getRight(), getBottom(), color);
            g.text(mc.font, text, getX() + (width - mc.font.width(text)) / 2, getY() + 2, color, true);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (!label.get().isEmpty()) super.mouseClicked(event, doubleClick);
            return false; // Otherwise the screen would give it the keyboard.
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            press.run();
        }

        @Override
        public ComponentPath nextFocusPath(FocusNavigationEvent event) {
            return null;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
