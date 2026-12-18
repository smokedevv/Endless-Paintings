package ua.smokedev1.endlesspaintings.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.data.PaletteData;
import ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder;
import ua.smokedev1.endlesspaintings.image.WorldImageStorage;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;
import ua.smokedev1.endlesspaintings.registry.ModItems;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Shareable Artist's Palette item:
 * - Export any named custom palette from the Easel into this item to give/trade to other players.
 * - Right-click in hand to import the stored palette into your Easel palettes.
 * - Right-click a hung painting (or right-click onto a Painting item in inventory) to copy that painting's colors!
 */
public final class ArtistPaletteItem extends Item {
	public static volatile Consumer<PaletteData> clientImporter = data -> {};

	public ArtistPaletteItem(Properties properties) {
		super(properties);
	}

	public static PaletteData getData(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return PaletteData.empty();
		PaletteData d = stack.get(ModDataComponents.PALETTE_DATA);
		return d != null ? d : PaletteData.empty();
	}

	public static void setData(ItemStack stack, PaletteData data) {
		if (stack == null || stack.isEmpty()) return;
		stack.set(ModDataComponents.PALETTE_DATA, data != null ? data : PaletteData.empty());
	}

	/**
	 * Server-side helper to extract a painting's color palette from WorldImageStorage onto an ArtistPaletteItem.
	 */
	public static boolean copyPaletteFromPainting(ItemStack paletteStack, PaintingData paintingData) {
		return copyPaletteFromPainting(paletteStack, paintingData, "");
	}

	/**
	 * Server-side helper to extract a painting's color palette, naming the palette after the painting's title
	 * (or an optional anvil custom name) rather than the player's username.
	 */
	public static boolean copyPaletteFromPainting(ItemStack paletteStack, PaintingData paintingData, String customItemTitle) {
		if (paletteStack == null || !paletteStack.is(ModItems.ARTIST_PALETTE)
				|| paintingData == null || !paintingData.hasValidHash()) {
			return false;
		}
		List<Integer> extracted = extractPaletteCached(paintingData.hash());
		if (extracted == null || extracted.isEmpty()) return false;
		String name = !paintingData.title().isEmpty()
				? paintingData.title()
				: (customItemTitle != null && !customItemTitle.isBlank() ? customItemTitle.trim() : "");
		setData(paletteStack, PaletteData.sanitized(name, extracted));
		return true;
	}

	// Images are immutable per hash, so a palette only has to be decoded once. Bounded LRU.
	private static final java.util.Map<String, List<Integer>> PALETTE_CACHE = java.util.Collections.synchronizedMap(
			new java.util.LinkedHashMap<>(64, 0.75F, true) {
				@Override
				protected boolean removeEldestEntry(java.util.Map.Entry<String, List<Integer>> eldest) {
					return size() > 128;
				}
			});
	private static final java.util.Map<java.util.UUID, Long> LAST_COPY_MS = new java.util.concurrent.ConcurrentHashMap<>();

	/** Per-player cooldown for copying a palette from a painting (it reads and decodes the image on the server thread). */
	public static boolean allowCopy(java.util.UUID playerUuid) {
		long now = System.currentTimeMillis();
		Long last = LAST_COPY_MS.get(playerUuid);
		if (last != null && now - last < 500L) return false;
		LAST_COPY_MS.put(playerUuid, now);
		return true;
	}

	private static @org.jetbrains.annotations.Nullable List<Integer> extractPaletteCached(String hash) {
		List<Integer> cached = PALETTE_CACHE.get(hash);
		if (cached != null) return cached;
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage == null) return null;
		Optional<byte[]> bytes = storage.readImage(hash);
		if (bytes.isEmpty()) return null;
		List<Integer> extracted = List.copyOf(ImageValidatorAndEncoder.extractPalette(bytes.get(), PaletteData.MAX_COLORS));
		PALETTE_CACHE.put(hash, extracted);
		return extracted;
	}

	public static Component displayPaletteName(PaletteData data) {
		if (data != null && !data.name().isEmpty()) {
			return Component.literal(data.name());
		}
		return Component.translatable("tooltip.endless_paintings.untitled");
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (player.isSpectator()) {
			return InteractionResultHolder.pass(stack);
		}
		PaletteData data = getData(stack);
		if (data.isEmpty()) {
			if (level.isClientSide) {
				player.displayClientMessage(Component.translatable("message.endless_paintings.palette_empty").withStyle(ChatFormatting.GRAY), true);
			}
			return InteractionResultHolder.pass(stack);
		}
		if (level.isClientSide) {
			clientImporter.accept(data);
			player.playSound(SoundEvents.BOOK_PAGE_TURN, 0.85F, 1.1F);
		} else {
			// Clear the palette upon import so it cannot be duplicated infinitely and becomes reusable
			if (stack.getCount() == 1) {
				setData(stack, PaletteData.empty());
			} else {
				stack.shrink(1);
				ItemStack emptied = new ItemStack(ModItems.ARTIST_PALETTE, 1);
				if (!player.getInventory().add(emptied)) {
					player.drop(emptied, false);
				}
			}
			player.containerMenu.broadcastChanges();
			level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN,
					net.minecraft.sounds.SoundSource.PLAYERS, 0.85F, 1.1F);
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
	}

	@Override
	public boolean overrideStackedOnOther(ItemStack paletteStack, Slot slot, ClickAction action, Player player) {
		if (action != ClickAction.SECONDARY || paletteStack.getCount() != 1) {
			return false;
		}
		ItemStack other = slot.getItem();
		if (other.is(ModItems.CUSTOM_PAINTING)) {
			PaintingData pData = other.get(ModDataComponents.PAINTING_DATA);
			if (pData != null && pData.hasValidHash()) {
				String customTitle = other.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)
						? other.getHoverName().getString() : "";
				if (!player.level().isClientSide && copyPaletteFromPainting(paletteStack, pData, customTitle)) {
					PaletteData copied = getData(paletteStack);
					player.displayClientMessage(Component.translatable("message.endless_paintings.palette_copied",
							displayPaletteName(copied), copied.colors().size()).withStyle(ChatFormatting.GOLD), true);
				}
				player.playSound(SoundEvents.DYE_USE, 0.85F, 1.1F);
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean overrideOtherStackedOnMe(ItemStack paletteStack, ItemStack carried, Slot slot, ClickAction action, Player player, SlotAccess access) {
		if (action != ClickAction.SECONDARY || !slot.allowModification(player) || paletteStack.getCount() != 1) {
			return false;
		}
		if (carried.is(ModItems.CUSTOM_PAINTING)) {
			PaintingData pData = carried.get(ModDataComponents.PAINTING_DATA);
			if (pData != null && pData.hasValidHash()) {
				String customTitle = carried.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)
						? carried.getHoverName().getString() : "";
				if (!player.level().isClientSide && copyPaletteFromPainting(paletteStack, pData, customTitle)) {
					PaletteData copied = getData(paletteStack);
					player.displayClientMessage(Component.translatable("message.endless_paintings.palette_copied",
							displayPaletteName(copied), copied.colors().size()).withStyle(ChatFormatting.GOLD), true);
				}
				slot.setChanged();
				player.playSound(SoundEvents.DYE_USE, 0.85F, 1.1F);
				return true;
			}
		}
		return false;
	}

	@Override
	public Component getName(ItemStack stack) {
		PaletteData d = getData(stack);
		if (!d.name().isEmpty()) {
			return Component.literal(d.name()).withStyle(ChatFormatting.GOLD);
		}
		return super.getName(stack);
	}

	@Override
	public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
		PaletteData d = getData(stack);
		return d.isEmpty() ? Optional.empty() : Optional.of(new PaletteTooltipData(d));
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
		PaletteData d = getData(stack);
		Component palIcon = Component.literal("\uE006")
				.withStyle(Style.EMPTY.withFont(EndlessPaintingsMod.id("icons")).withColor(0xFFFFFF));
		if (d.isEmpty()) {
			tooltip.add(Component.empty().append(palIcon).append(Component.literal(" "))
					.append(Component.translatable("tooltip.endless_paintings.artist_palette_empty")
							.withStyle(Style.EMPTY.withColor(0x9E9284))));
		} else {
			tooltip.add(Component.empty().append(palIcon).append(Component.literal(" "))
					.append(Component.translatable("tooltip.endless_paintings.artist_palette_count", d.colors().size())
							.withStyle(Style.EMPTY.withColor(0xF2D488))));
		}
	}
}
