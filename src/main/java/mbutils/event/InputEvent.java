package mbutils.event;

import net.minecraft.client.input.KeyEvent;

public interface InputEvent {
    interface MouseButton {
        record Pre() implements Event {}
    }

    /** Not for keys that a screen used. */
    record Key(KeyEvent getKeyEvent, int getAction) implements Event {}

    /** The player attacks, uses or picks what they look at. The game reads its hitResult after this. */
    record InteractionKeyMappingTriggered() implements Event {}
}
