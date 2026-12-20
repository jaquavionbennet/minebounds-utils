package mbutils.modules;

import mbutils.Module;

/** Keeps 2,000 messages instead of 100. {@link Chat} does it. */
public final class ChatHistory extends Module {
    public ChatHistory() {
        super("Chat history", "Keeps the last 2,000 chat messages to scroll back through, instead of 100.", false);
        Chat.init();
    }
}
