package mbutils.modules;

import java.util.List;
import mbutils.Module;

/** Every module, in menu order. This package is what the live link hot-reloads. */
public final class All {
    public static List<Module> modules() {
        return List.of(new HidePlayers(), new AutoUpgrade(), new MapFinder(), new BackpackOverlay(), new MineIntegrity(), new NpcTrails(), new BuildStats(), new Discord(), new QueueAlert());
    }
}
