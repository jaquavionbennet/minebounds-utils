package mbutils.modules;

import mbutils.Module;

/** Makes guild and private messages stand out. {@link Chat} does it. */
public final class ChatColors extends Module {
    public ChatColors() {
        super("Chat colors", "Guild messages in green and private messages in pink, with a bar in front. This mod's own are always gold.", false);
    }
}
