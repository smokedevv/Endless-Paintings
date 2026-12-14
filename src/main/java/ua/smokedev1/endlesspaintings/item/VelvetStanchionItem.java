package ua.smokedev1.endlesspaintings.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity;

import java.util.Optional;

/**
 * Velvet Rope Stanchion item: remembers the rope colour it was dyed with (vanilla BASE_COLOR component),
 * so a re-placed post keeps pulling ropes in the same colour, and displays a miniature rope swatch in its tooltip.
 */
public final class VelvetStanchionItem extends BlockItem {
	public VelvetStanchionItem(Block block, Properties properties) {
		super(block, properties);
	}

	@Override
	public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
		DyeColor color = stack.get(DataComponents.BASE_COLOR);
		int colorId = color != null ? color.getId() : VelvetStanchionBlockEntity.DEFAULT_COLOR;
		int rgb = VelvetStanchionBlockEntity.rgbFor(colorId);
		Component name = color != null
				? Component.translatable("color.minecraft." + color.getName())
				: Component.translatable("tooltip.endless_paintings.rope_color_default");
		return Optional.of(new RopeColorTooltipData(rgb, name));
	}
}
