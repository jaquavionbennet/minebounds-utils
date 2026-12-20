package mbutils.event;

import net.minecraft.network.chat.Component;

public interface ClientChatReceivedEvent {
    record System(Component getMessage, boolean isOverlay) implements Event {}

    /** Without the name in front. */
    record Player(Component getMessage) implements Event {}
}
