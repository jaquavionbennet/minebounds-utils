package mbutils.event;

public interface ClientPlayerNetworkEvent {
    record LoggingOut() implements Event {}
}
