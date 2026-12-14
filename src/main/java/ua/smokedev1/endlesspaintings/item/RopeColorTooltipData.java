package ua.smokedev1.endlesspaintings.item;

import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

/**
 * Tooltip payload for {@link VelvetStanchionItem} showing a miniature dyed velvet rope with brass clasps
 * alongside the rope's colour name.
 */
public record RopeColorTooltipData(int rgb, Component colorName) implements TooltipComponent {
}
