package mbutils.modules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.network.chat.Component;
import net.minecraft.world.BossEvent;

/** The server's HUD, which is text in boss bars. Modules look at it every tick, so it's only read again after it has changed. */
final class Hud {
    /** Icons between the texts. */
    static final Pattern ICONS = Pattern.compile("[\\uE000-\\uF8FF\\x{F0000}-\\x{10FFFF}]+");
    /** There's a hair space between a number and its unit. */
    private static final Pattern SPACES = Pattern.compile("[\\s\\u2000-\\u200A\\u00A0]+");

    private static List<Component> names = List.of();
    private static List<List<String>> texts = List.of();
    private static int version, textsVersion;

    private Hud() {}

    @SuppressWarnings("unchecked")
    private static Iterable<? extends BossEvent> bars() {
        return ((Map<?, ? extends BossEvent>) AutoUpgrade.get(BossHealthOverlay.class, Minecraft.getInstance().gui.hud.getBossOverlay(), "events")).values();
    }

    /** Another number after every change. The game replaces a bar's name and never edits it. */
    static int version() {
        int n = 0;
        boolean same = true;
        for (BossEvent bar : bars()) {
            same &= n < names.size() && names.get(n) == bar.getName();
            n++;
        }
        if (same && n == names.size()) return version;
        names = new ArrayList<>();
        for (BossEvent bar : bars()) names.add(bar.getName());
        return ++version;
    }

    /** What each bar says, in order. */
    static List<Component> names() {
        version();
        return names;
    }

    /** The pieces of text in each bar. */
    static List<List<String>> texts() {
        if (version() != textsVersion) {
            textsVersion = version;
            texts = names.stream().map(Hud::split).toList();
        }
        return texts;
    }

    private static List<String> split(Component name) {
        List<String> r = new ArrayList<>();
        for (String s : ICONS.split(name.getString())) if (!s.isBlank()) r.add(SPACES.matcher(s).replaceAll(" ").strip());
        return r;
    }
}
