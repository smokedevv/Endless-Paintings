package ua.smokedev1.endlesspaintings.item;

import net.minecraft.world.inventory.tooltip.TooltipComponent;
import ua.smokedev1.endlesspaintings.data.PaletteData;

public record PaletteTooltipData(PaletteData palette) implements TooltipComponent {
}
