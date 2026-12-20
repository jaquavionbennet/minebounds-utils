package mbutils.event;

/** The player sends a message, not a command. */
public final class ClientChatEvent extends Event.Cancelable {
    private final String message;

    public ClientChatEvent(String message) {
        this.message = message;
    }

    public String getMessage() {
        return message;
    }
}
