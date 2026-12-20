package mbutils.modules;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import mbutils.Module;
import mbutils.Modules;
import mbutils.modules.GuildMenu.Guild;
import mbutils.modules.GuildMenu.Member;
import net.minecraft.world.phys.Vec3;

/**
 * Says in chat when a guild member comes online, joins or leaves, and when the vault changes. The server announces none of it,
 * so this looks in the guild menu now and then: only when the player pauses for a moment, and never while they're away.
 */
public final class GuildAlerts extends Module {
    private static final long EVERY_MS = 120_000;
    private static final int STILL_TICKS = 20;

    private long lookedAt;
    private int still;
    /** Moved since the last look. Someone who is away doesn't, so nothing is asked for them. */
    private boolean moved;
    private Vec3 was;

    public GuildAlerts() {
        super("Guild alerts", "Tells you when a guild member comes online, joins or leaves, and when the vault changes. Looks in the guild menu at most every 2 minutes, when you stop for a second.", true);
        GuildMenu.changed = (before, now) -> {
            if (enabled && Modules.get(name) == this) compare(before, now);
        };
    }

    @Override
    public void onTick() {
        Vec3 at = mc.player.position();
        if (was != null && !at.equals(was)) moved = true;
        boolean busy = !at.equals(was) || mc.gui.screen() != null || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown();
        was = at;
        still = busy ? 0 : still + 1;
        if (still < STILL_TICKS || !moved || Discord.guild().isEmpty() || System.currentTimeMillis() - lookedAt < EVERY_MS) return;
        lookedAt = System.currentTimeMillis();
        moved = false;
        GuildMenu.read();
    }

    private void compare(Guild before, Guild now) {
        lookedAt = System.currentTimeMillis();
        if (before == null || !before.name().equals(now.name())) return;
        Map<String, Member> old = new HashMap<>();
        before.members().forEach(m -> old.put(m.name(), m));
        String me = mc.player.getScoreboardName();
        for (Member m : now.members()) {
            Member b = old.remove(m.name());
            if (m.name().equals(me)) continue;
            if (b == null) tell(m.name() + " joined the guild.");
            else if (m.online() && !b.online()) tell(m.name() + " is online.");
        }
        old.remove(me);
        old.keySet().forEach(n -> tell(n + " left the guild."));
        long more = now.vault() - before.vault();
        if (more != 0) tell(String.format(Locale.ROOT, "vault %+,d gems, now %,d.", more, now.vault()));
    }

    private static void tell(String what) {
        Modules.say("Guild: " + what);
    }
}
