package ua.smokedev1.endlesspaintings.item;

import net.minecraft.world.inventory.tooltip.TooltipComponent;
import ua.smokedev1.endlesspaintings.data.PaintingData;

/**
 * Carries PaintingData from CustomPaintingItem#getTooltipImage to the client-side ClientPaintingTooltip renderer.
 */
public record PaintingTooltipData(PaintingData data) implements TooltipComponent {
}
