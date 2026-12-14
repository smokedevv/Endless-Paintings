package ua.smokedev1.endlesspaintings.item;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import ua.smokedev1.endlesspaintings.data.EaselPaintData;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;

import java.util.List;

/**
 * Concentrated artist's paint loaded into a Paint Bucket.
 * Amount per unit is configurable via the {@code endless_paintings:easel_paint} DataComponent (default 1,024 px).
 */
public final class EaselPaintItem extends Item {
	public static final int PAINT_PER_UNIT = EaselPaintData.DEFAULT_MAX_AMOUNT;

	public EaselPaintItem(Properties properties) {
		super(properties);
	}

	public static EaselPaintData getData(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return EaselPaintData.DEFAULT;
		}
		EaselPaintData data = stack.get(ModDataComponents.EASEL_PAINT_DATA);
		Integer legacyAmount = stack.get(ModDataComponents.PAINT_AMOUNT);
		if (data != null) {
			if (legacyAmount != null && data.maxAmount() == PAINT_PER_UNIT && legacyAmount > 0) {
				return EaselPaintData.sanitized(legacyAmount);
			}
			return data;
		}
		if (legacyAmount != null && legacyAmount > 0) {
			return EaselPaintData.sanitized(legacyAmount);
		}
		return EaselPaintData.DEFAULT;
	}

	public static int getPaintAmount(ItemStack stack) {
		return getData(stack).maxAmount();
	}

	public static void setPaintAmount(ItemStack stack, int amount) {
		if (stack == null || stack.isEmpty()) return;
		stack.set(ModDataComponents.EASEL_PAINT_DATA, EaselPaintData.sanitized(Mth.clamp(amount, EaselPaintData.MIN_MAX_AMOUNT, EaselPaintData.MAX_MAX_AMOUNT)));
		stack.remove(ModDataComponents.PAINT_AMOUNT);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
		int amount = getPaintAmount(stack);
		Component dropIcon = Component.literal("\uE00B")
				.withStyle(Style.EMPTY.withFont(ua.smokedev1.endlesspaintings.EndlessPaintingsMod.id("icons")).withColor(0xFFFFFF));
		tooltipComponents.add(Component.empty().append(dropIcon).append(Component.literal(" "))
				.append(Component.translatable("tooltip.endless_paintings.easel_paint_amount", amount)
						.withStyle(Style.EMPTY.withColor(0xF2D488))));
	}
}
