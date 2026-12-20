package mbutils.modules;

import java.util.Locale;

/** What a pickaxe looks like. The names are saved and sent to other players' games, so they can't change. */
record Look(Coating coating, Effect effect, Colors colors) {
    static final Look PLAIN = new Look(Coating.NONE, Effect.NONE, Colors.RED);

    /** The order is the number the shader knows them by. */
    enum Coating { NONE, HAKI, GOLD, MAGMA, FROST, GALAXY, RAINBOW, EMERALD, TOXIC, HOLOGRAM, VOID, CHROME, SAKURA, FLAME, STORM }

    enum Effect { NONE, LIGHTNING, EMBERS, ORBIT, STARS, AURA }

    /** The middle of a bolt or spark, and the light around it. */
    enum Colors {
        BLACK_RED(0x060003, 0xFF1020), BLACK_PURPLE(0x05000A, 0xA030FF), RED(0xFFD0C8, 0xFF2818), ORANGE(0xFFF0C0, 0xFF7A10), GOLD(0xFFFFE0, 0xFFC020), GREEN(0xE0FFE0, 0x28F048),
        CYAN(0xE8FFFF, 0x20D8FF), BLUE(0xE0ECFF, 0x3068FF), PURPLE(0xF4E0FF, 0xB040FF), PINK(0xFFF0F8, 0xFF60B8), WHITE(0xFFFFFF, 0xC8D8F0), RAINBOW(0xFFFFFF, 0);

        final int core, glow;

        Colors(int core, int glow) {
            this.core = core;
            this.glow = glow;
        }
    }

    boolean plain() {
        return coating == Coating.NONE && effect == Effect.NONE;
    }

    String id() {
        return (coating + "/" + effect + "/" + colors).toLowerCase(Locale.ROOT);
    }

    /** Null if it has something this version doesn't know. */
    static Look of(String id) {
        try {
            String[] p = id.toUpperCase(Locale.ROOT).split("/");
            return p.length == 3 ? new Look(Coating.valueOf(p[0]), Effect.valueOf(p[1]), Colors.valueOf(p[2])) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
