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
import ua.smokedev1.endlesspaintings.data.PaintBucketData;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;
import ua.smokedev1.endlesspaintings.registry.ModItems;

import java.util.List;

/**
 * Craftable Paint Bucket storing pixel paint via the {@code endless_paintings:paint_bucket} DataComponent
 * (amount, capacity, infinite). Supports legacy {@code endless_paintings:paint_amount} seamlessly.
 * Right-click with Easel Paint in inventory (Bundle-style) to load paint, then use in an Easel or Copy Table.
 */
public final class PaintBucketItem extends Item {
	public static final int MAX_PAINT = PaintBucketData.DEFAULT_MAX_AMOUNT;

	public PaintBucketItem(Properties properties) {
		super(properties);
	}

	public static PaintBucketData getData(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return PaintBucketData.empty();
		}
		PaintBucketData data = stack.get(ModDataComponents.PAINT_BUCKET_DATA);
		Integer legacyAmount = stack.get(ModDataComponents.PAINT_AMOUNT);
		if (data != null) {
			// If a command set legacy paint_amount alongside default empty paint_bucket, honor legacy override when data is default empty
			if (legacyAmount != null && data.amount() == 0 && data.maxAmount() == MAX_PAINT && !data.infinite() && legacyAmount > 0) {
				return PaintBucketData.sanitized(legacyAmount, data.maxAmount(), false);
			}
			return data;
		}
		if (legacyAmount != null) {
			return PaintBucketData.sanitized(legacyAmount, MAX_PAINT, false);
		}
		return PaintBucketData.empty();
	}

	public static void setData(ItemStack stack, PaintBucketData data) {
		if (stack == null || stack.isEmpty()) return;
		PaintBucketData safe = data != null ? data : PaintBucketData.empty();
		stack.set(ModDataComponents.PAINT_BUCKET_DATA, safe);
		stack.remove(ModDataComponents.PAINT_AMOUNT);
	}

	public static int getPaint(ItemStack stack) {
		return getData(stack).amount();
	}

	public static int getMaxPaint(ItemStack stack) {
		return getData(stack).maxAmount();
	}

	public static boolean isInfinite(ItemStack stack) {
		return getData(stack).infinite();
	}

	public static void setPaint(ItemStack stack, int amount) {
		if (stack == null || stack.isEmpty()) return;
		PaintBucketData cur = getData(stack);
		setData(stack, cur.withAmount(amount));
	}

	public static void addPaint(ItemStack stack, int delta) {
		if (stack == null || stack.isEmpty() || delta == 0) return;
		PaintBucketData cur = getData(stack);
		if (cur.infinite()) return;
		setData(stack, cur.withAdded(delta));
	}

	public static ItemStack createFilled(int amount) {
		ItemStack stack = new ItemStack(ModItems.PAINT_BUCKET);
		setPaint(stack, amount);
		return stack;
	}

	@Override
	public boolean overrideStackedOnOther(ItemStack bucketStack, Slot slot, ClickAction action, Player player) {
		if (action != ClickAction.SECONDARY || bucketStack.getCount() != 1 || !slot.allowModification(player)) {
			return false;
		}
		ItemStack other = slot.getItem();
		if (other.is(ModItems.EASEL_PAINT)) {
			PaintBucketData data = getData(bucketStack);
			int unitAmount = EaselPaintItem.getPaintAmount(other);
			// Only take a whole unit when it fits completely, so no paint is thrown away
			if (!data.infinite() && unitAmount > 0 && data.maxAmount() - data.amount() >= unitAmount) {
				setData(bucketStack, data.withAdded(unitAmount));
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
		if (action != ClickAction.SECONDARY || bucketStack.getCount() != 1 || !slot.allowModification(player)) {
			return false;
		}
		if (carried.is(ModItems.EASEL_PAINT)) {
			PaintBucketData data = getData(bucketStack);
			int unitAmount = EaselPaintItem.getPaintAmount(carried);
			// Only take a whole unit when it fits completely, so no paint is thrown away
			if (!data.infinite() && unitAmount > 0 && data.maxAmount() - data.amount() >= unitAmount) {
				setData(bucketStack, data.withAdded(unitAmount));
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
		PaintBucketData data = getData(stack);
		return data.infinite() || data.amount() > 0;
	}

	@Override
	public int getBarWidth(ItemStack stack) {
		PaintBucketData data = getData(stack);
		if (data.infinite()) return 13;
		return Mth.clamp(Math.round(13.0F * data.amount() / (float) Math.max(1, data.maxAmount())), 0, 13);
	}

	@Override
	public int getBarColor(ItemStack stack) {
		return isInfinite(stack) ? 0xF5D97E : 0xE8B848;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
		PaintBucketData data = getData(stack);
		Component bucketIcon = Component.literal("\uE00A")
				.withStyle(Style.EMPTY.withFont(ua.smokedev1.endlesspaintings.EndlessPaintingsMod.id("icons")).withColor(0xFFFFFF));
		if (data.infinite()) {
			tooltipComponents.add(Component.empty().append(bucketIcon).append(Component.literal(" "))
					.append(Component.translatable("tooltip.endless_paintings.paint_bucket_infinite")
							.withStyle(Style.EMPTY.withColor(0xF5D97E))));
		} else if (data.amount() <= 0) {
			tooltipComponents.add(Component.empty().append(bucketIcon).append(Component.literal(" "))
					.append(Component.translatable("tooltip.endless_paintings.paint_bucket_empty_cap", data.maxAmount())
							.withStyle(Style.EMPTY.withColor(0x9E9284))));
		} else {
			tooltipComponents.add(Component.empty().append(bucketIcon).append(Component.literal(" "))
					.append(Component.translatable("tooltip.endless_paintings.paint_bucket_level", data.amount(), data.maxAmount())
							.withStyle(Style.EMPTY.withColor(0xF2D488))));
		}
	}
}
