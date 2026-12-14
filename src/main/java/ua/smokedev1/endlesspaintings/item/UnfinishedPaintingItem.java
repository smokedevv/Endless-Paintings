package ua.smokedev1.endlesspaintings.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;

import java.util.List;

/**
 * Carries a work-in-progress painted sketch (referenced by SHA-256 hash in WorldImageStorage,
 * keeping ItemStack NBT tiny and chunk-ban proof). Can be placed back into any Easel to resume painting.
 */
public final class UnfinishedPaintingItem extends Item {
	public UnfinishedPaintingItem(Properties properties) {
		super(properties);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
		PaintingData data = stack.get(ModDataComponents.PAINTING_DATA);
		if (data != null) {
			tooltipComponents.add(Component.literal(
					data.widthBlocks() + "×" + data.heightBlocks()
							+ " (" + data.effectivePixelWidth() + "×" + data.effectivePixelHeight() + ")"
			).withStyle(ChatFormatting.GOLD));
		}
		tooltipComponents.add(Component.translatable("tooltip.endless_paintings.unfinished_hint").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
	}
}
