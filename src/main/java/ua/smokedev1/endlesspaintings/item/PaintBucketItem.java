package ua.smokedev1.endlesspaintings.item;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;
import ua.smokedev1.endlesspaintings.registry.ModItems;

import java.util.List;

/**
 * Craftable empty Paint Bucket that holds up to 4,096 px of Easel Paint.
 * Right-click with Easel Paint in inventory (Bundle-style) to load paint,
 * then pour into an Artist's Easel (in-world right-click or via the Easel's Paint Slot).
 */
public final class PaintBucketItem extends Item {
	public static final int MAX_PAINT = 4096;

	public PaintBucketItem(Properties properties) {
		super(properties);
	}

	public static int getPaint(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return 0;
		return Mth.clamp(stack.getOrDefault(ModDataComponents.PAINT_AMOUNT, 0), 0, MAX_PAINT);
	}

	public static void setPaint(ItemStack stack, int amount) {
		int clamped = Mth.clamp(amount, 0, MAX_PAINT);
		if (clamped <= 0) {
			stack.remove(ModDataComponents.PAINT_AMOUNT);
		} else {
			stack.set(ModDataComponents.PAINT_AMOUNT, clamped);
		}
	}

	public static ItemStack createFilled(int amount) {
		ItemStack stack = new ItemStack(ModItems.PAINT_BUCKET);
		setPaint(stack, amount);
		return stack;
	}

	@Override
	public boolean overrideStackedOnOther(ItemStack bucketStack, Slot slot, ClickAction action, Player player) {
		if (action != ClickAction.SECONDARY) {
			return false;
		}
		ItemStack other = slot.getItem();
		if (other.is(ModItems.EASEL_PAINT)) {
			int cur = getPaint(bucketStack);
			if (cur < MAX_PAINT) {
				setPaint(bucketStack, cur + EaselPaintItem.PAINT_PER_UNIT);
				other.shrink(1);
				slot.setChanged();
				player.playSound(SoundEvents.BUNDLE_INSERT, 0.85F, 1.0F);
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean overrideOtherStackedOnMe(ItemStack bucketStack, ItemStack carried, Slot slot, ClickAction action, Player player, SlotAccess access) {
		if (action != ClickAction.SECONDARY || !slot.allowModification(player)) {
			return false;
		}
		if (carried.is(ModItems.EASEL_PAINT)) {
			int cur = getPaint(bucketStack);
			if (cur < MAX_PAINT) {
				setPaint(bucketStack, cur + EaselPaintItem.PAINT_PER_UNIT);
				carried.shrink(1);
				slot.setChanged();
				player.playSound(SoundEvents.BUNDLE_INSERT, 0.85F, 1.0F);
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean isBarVisible(ItemStack stack) {
		return getPaint(stack) > 0;
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		return Math.round(13.0F * getPaint(stack) / (float) MAX_PAINT);
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return 0xE8B848;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
		int paint = getPaint(stack);
		Component bucketIcon = Component.literal("\uE00A")
				.withStyle(Style.EMPTY.withFont(ua.smokedev1.endlesspaintings.EndlessPaintingsMod.id("icons")).withColor(0xFFFFFF));
		if (paint <= 0) {
			tooltipComponents.add(Component.empty().append(bucketIcon).append(Component.literal(" "))
					.append(Component.translatable("tooltip.endless_paintings.paint_bucket_empty")
							.withStyle(Style.EMPTY.withColor(0x9E9284))));
		} else {
			tooltipComponents.add(Component.empty().append(bucketIcon).append(Component.literal(" "))
					.append(Component.translatable("tooltip.endless_paintings.paint_bucket_level", paint, MAX_PAINT)
							.withStyle(Style.EMPTY.withColor(0xF2D488))));
		}
	}
}
