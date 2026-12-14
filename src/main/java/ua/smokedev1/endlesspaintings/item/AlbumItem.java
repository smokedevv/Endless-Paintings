package ua.smokedev1.endlesspaintings.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.AlbumData;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;
import ua.smokedev1.endlesspaintings.registry.ModItems;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * Openable, signable Artist's Album that holds up to 16 paintings.
 * - Right-click in hand opens the 2-page interactive AlbumScreen.
 * - Bundle-style inventory interaction: click a CustomPaintingItem onto an unsigned Album to store it!
 */
public final class AlbumItem extends Item {
	private static final ResourceLocation ICON_FONT = EndlessPaintingsMod.id("icons");
	private static final String ICON_AUTHOR = "\uE003";
	private static final String ICON_CANVAS = "\uE004";
	private static final String ICON_LOCK = "\uE007";

	public static volatile BiConsumer<InteractionHand, ItemStack> clientOpener = (hand, stack) -> {};

	public AlbumItem(Properties properties) {
		super(properties);
	}

	private static Component icon(String glyph) {
		return Component.literal(glyph).withStyle(Style.EMPTY.withFont(ICON_FONT).withColor(0xFFFFFF));
	}

	public static AlbumData getData(ItemStack stack) {
		AlbumData d = stack.get(ModDataComponents.ALBUM_DATA);
		return d != null ? d : AlbumData.empty();
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (level.isClientSide) {
			clientOpener.accept(hand, stack);
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
	}

	@Override
	public boolean overrideOtherStackedOnMe(ItemStack albumStack, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess access) {
		if (action != ClickAction.SECONDARY || !slot.allowModification(player)) {
			return false;
		}
		// Anti-dupe: never mutate stacked albums (even if spawned via /give with count > 1)
		if (albumStack.getCount() != 1 || !other.is(ModItems.CUSTOM_PAINTING)) {
			return false;
		}
		AlbumData album = getData(albumStack);
		if (!album.canAdd()) {
			return false;
		}
		PaintingData pData = other.get(ModDataComponents.PAINTING_DATA);
		if (pData == null || !pData.hasValidHash()) {
			return false;
		}
		albumStack.set(ModDataComponents.ALBUM_DATA, album.withAdded(pData));
		other.shrink(1);
		slot.setChanged();
		player.playSound(SoundEvents.BOOK_PAGE_TURN, 0.85F, 1.0F);
		return true;
	}

	@Override
	public Component getName(ItemStack stack) {
		AlbumData d = getData(stack);
		if (!d.title().isEmpty()) {
			return Component.literal(d.title()).withStyle(d.signed() ? ChatFormatting.GOLD : ChatFormatting.WHITE);
		}
		return super.getName(stack);
	}

	@Override
	public boolean isFoil(ItemStack stack) {
		return getData(stack).signed();
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
		AlbumData d = getData(stack);
		if (d.signed()) {
			tooltip.add(Component.empty()
					.append(icon(ICON_LOCK))
					.append(Component.literal(" "))
					.append(Component.translatable("tooltip.endless_paintings.album_signed")
							.withStyle(Style.EMPTY.withColor(0xF2D488))));
			if (!d.authorName().isEmpty()) {
				tooltip.add(Component.empty()
						.append(icon(ICON_AUTHOR))
						.append(Component.literal(" "))
						.append(Component.translatable("tooltip.endless_paintings.album_by", d.authorName())
								.withStyle(Style.EMPTY.withColor(0xE8D8BE))));
			}
		}
		tooltip.add(Component.empty()
				.append(icon(ICON_CANVAS))
				.append(Component.literal(" "))
				.append(Component.translatable("tooltip.endless_paintings.album_count", d.paintings().size(), AlbumData.MAX_PAINTINGS)
						.withStyle(Style.EMPTY.withColor(0xB0A496))));
		if (!d.signed()) {
			tooltip.add(Component.translatable("tooltip.endless_paintings.album_hint").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
