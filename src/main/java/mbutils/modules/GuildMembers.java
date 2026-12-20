package mbutils.modules;

import com.mojang.blaze3d.platform.InputConstants;
import mbutils.Module;

/** Opens the table of the player's guild. */
public final class GuildMembers extends Module {
    public GuildMembers() {
        super("Guild members", "Everyone in your guild in one table: online or not, rank, guild XP, gems and XP. Click a name to message them.", false);
        key = InputConstants.getKey("key.keyboard.b");
        GuildMenu.init();
    }

    @Override
    public void onPress() {
        if (mc.gui.screen() == null) mc.gui.setScreen(new GuildMembersScreen());
    }
}
