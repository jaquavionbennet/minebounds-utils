package mbutils.modules;

import java.util.List;
import mbutils.Module;

/** Every module, in menu order. This package is what the live link hot-reloads. */
public final class All {
    public static List<Module> modules() {
        return List.of(new HidePlayers(), new BlockParticles(), new AutoUpgrade(), new EnchantPresets(), new PreviousPreset(), new MapFinder(), new BackpackOverlay(), new MineIntegrity(), new NpcTrails(), new Collectibles(), new PickaxeLooks(), new TreasureMaps(), new BuildStats(), new Leaderboard(), new GuildMembers(), new GuildAlerts(), new ChatHistory(), new ChatTabs(), new ChatColors(), new Discord(), new QueueAlert(), new ToggleMining());
    }
}
