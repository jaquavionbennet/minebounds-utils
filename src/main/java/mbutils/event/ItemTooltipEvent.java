package mbutils.event;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public record ItemTooltipEvent(ItemStack getItemStack, List<Component> getToolTip) implements Event {}
