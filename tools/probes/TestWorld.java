import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Creates a singleplayer creative test world. Dev client only. */
public class TestWorld {
    public static Object run(Minecraft mc) {
        if (mc.level != null) return "already in a world";
        var settings = new LevelSettings("Test", GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
        mc.execute(() -> mc.createWorldOpenFlows().createFreshLevel("Test-" + System.currentTimeMillis(), settings, new WorldOptions(1, false, false),
                WorldPresets::createTestWorldDimensions, new TitleScreen()));
        return "creating";
    }
}
