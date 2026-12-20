package mbutils.modules;

import com.mojang.blaze3d.platform.InputConstants;
import mbutils.Module;
import mbutils.Modules;

/** Only here to have a key of its own. */
public final class PreviousPreset extends Module {
    public PreviousPreset() {
        super("Previous preset", "Puts on the enchant preset before the current one. The key for the next one belongs to Enchant presets.", false);
        key = InputConstants.getKey("key.keyboard.left");
    }

    @Override
    public void onPress() {
        if (Modules.get("Enchant presets") instanceof EnchantPresets p && p.enabled) p.cycle(-1);
    }
}
