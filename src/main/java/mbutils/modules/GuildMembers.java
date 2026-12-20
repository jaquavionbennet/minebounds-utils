package mbutils.modules;

import com.mojang.blaze3d.platform.InputConstants;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import net.minecraft.client.gui.screens.dialog.DialogConnectionAccess;
import net.minecraft.client.gui.screens.dialog.DialogScreen;
import net.minecraft.server.dialog.Dialog;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Opens the table of the player's guild. */
public final class GuildMembers extends Module {
    public GuildMembers() {
        super("Guild members", "Everyone in your guild in one table: online or not, rank, guild XP, gems, XP and what they gave to the vault. Click a name to message them.", false);
        key = InputConstants.getKey("key.keyboard.b");
        GuildMenu.init();
        // The log is read without showing it, but only for the table.
        MbUtils.listen(ScreenEvent.Opening.class, e -> {
            if (Modules.get(name) != this || !(e.getCurrentScreen() instanceof GuildMembersScreen table) || !(e.getNewScreen() instanceof DialogScreen<?> s)) return;
            Dialog d = (Dialog) AutoUpgrade.get(DialogScreen.class, s, "dialog");
            if (!s.getTitle().getString().contains("Guild Logs")) return;
            e.setCanceled(true);
            table.log(d, (DialogConnectionAccess) AutoUpgrade.get(DialogScreen.class, s, "connectionAccess"));
        });
    }

    @Override
    public void onPress() {
        if (mc.gui.screen() == null) mc.gui.setScreen(new GuildMembersScreen());
    }
}
