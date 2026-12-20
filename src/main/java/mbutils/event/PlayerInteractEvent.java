package mbutils.event;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;

public interface PlayerInteractEvent {
    /** Before every hit, so in every tick of breaking a block. The block may be gone right after. */
    record LeftClickBlock(Player getEntity, BlockPos getPos) implements Event {}
}
