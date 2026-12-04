package ua.smokedev1.endlesspaintings.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import ua.smokedev1.endlesspaintings.data.FrameStyle;

import java.util.List;

/**
 * Craftable ornate picture frame item. Right-click any hung CustomPaintingEntity to apply.
 */
public final class PaintingFrameItem extends Item {
	private final FrameStyle style;

	public PaintingFrameItem(FrameStyle style, Properties properties) {
		super(properties);
		this.style = style;
	}

	public FrameStyle getStyle() {
		return style;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
		tooltipComponents.add(Component.translatable("tooltip.endless_paintings.frame_hint").withStyle(ChatFormatting.GRAY));
	}
}
