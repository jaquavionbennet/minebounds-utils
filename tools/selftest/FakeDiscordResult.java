import net.minecraft.client.Minecraft;

/** Once the first card is in, the player writes in chat with a guild tag. Once that shows, the module is switched off. */
public class FakeDiscordResult {
    public static Object run(Minecraft mc) {
        String got = System.getProperty("mbutils.discord.got");
        var m = mbutils.Modules.get("Discord status");
        String me = mc.player.getScoreboardName();
        if (got.lines().count() == 2) {
            m.onChat("AURA \uA8F9 \uA8EA  " + me + ": hi");
            m.onChat("\uA8F9 \uA8EA  Someone: " + me + ": hi"); // Not the player's.
        }
        if (got.lines().count() == 3) m.enabled = false;
        return got;
    }
}
