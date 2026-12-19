package ua.smokedev1.endlesspaintings.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.entity.CustomPaintingEntity;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;

import java.util.List;
import java.util.Optional;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

public final class CustomPaintingItem extends Item {
	private static final net.minecraft.resources.ResourceLocation ICON_FONT =
			ua.smokedev1.endlesspaintings.EndlessPaintingsMod.id("icons");
	private static final String ICON_ORIGINAL = "\uE001";
	private static final String ICON_COPY = "\uE002";
	private static final String ICON_AUTHOR = "\uE003";
	private static final String ICON_SIZE = "\uE004";
	private static final String ICON_FRAME = "\uE005";

	public CustomPaintingItem(Properties properties) {
		super(properties);
	}

	/** Crafting a framed painting (the erase recipe) gives the frame back instead of destroying it. */
	@Override
	public ItemStack getRecipeRemainder(ItemStack stack) {
		PaintingData data = stack.get(ModDataComponents.PAINTING_DATA);
		Item frame = data != null ? CustomPaintingEntity.frameItemFor(data.frameStyle()) : null;
		return frame != null ? new ItemStack(frame) : ItemStack.EMPTY;
	}

	private static Component icon(String glyph) {
		return Component.literal(glyph).withStyle(
				net.minecraft.network.chat.Style.EMPTY.withFont(ICON_FONT).withColor(0xFFFFFF));
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		BlockPos clickedPos = context.getClickedPos();
		Direction clickedFace = context.getClickedFace();
		if (clickedFace.getAxis().isVertical()) {
			return InteractionResult.FAIL;
		}

		BlockPos placePos = clickedPos.relative(clickedFace);
		Player player = context.getPlayer();
		ItemStack stack = context.getItemInHand();
		if (player != null && !player.mayUseItemAt(placePos, clickedFace, stack)) {
			return InteractionResult.FAIL;
		}

		Level level = context.getLevel();
		PaintingData data = stack.getOrDefault(ModDataComponents.PAINTING_DATA, PaintingData.empty());
		CustomPaintingEntity entity = CustomPaintingEntity.create(level, placePos, clickedFace, data);

		if (entity.survives()) {
			if (!level.isClientSide) {
				entity.playPlacementSound();
				level.gameEvent(player, GameEvent.ENTITY_PLACE, entity.position());
				level.addFreshEntity(entity);
				if (player instanceof net.minecraft.server.level.ServerPlayer sp && data.hasValidHash()) {
					ua.smokedev1.endlesspaintings.registry.ModAdvancements.recordHungPainting(sp, data.hash());
				}
			}
			if (player == null || !player.getAbilities().instabuild) {
				stack.shrink(1);
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
		return InteractionResult.CONSUME;
	}

	@Override
	public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
		PaintingData data = stack.get(ModDataComponents.PAINTING_DATA);
		if (data != null && data.hasValidHash()) {
			return Optional.of(new PaintingTooltipData(data));
		}
		return Optional.empty();
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
		PaintingData data = stack.get(ModDataComponents.PAINTING_DATA);
		if (data == null) {
			tooltipComponents.add(Component.translatable("tooltip.endless_paintings.missing_image").withStyle(ChatFormatting.RED));
			return;
		}

		// 1. Title line
		if (!data.title().isEmpty()) {
			tooltipComponents.add(Component.literal("«" + data.title() + "»")
					.withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0xF2D488)));
		} else {
			tooltipComponents.add(Component.translatable("tooltip.endless_paintings.untitled")
					.withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0x9E9284).withItalic(true)));
		}

		// 2. Original / Copy pixel-art badge
		if (data.copy()) {
			tooltipComponents.add(Component.empty()
					.append(icon(ICON_COPY))
					.append(Component.literal(" "))
					.append(Component.translatable("tooltip.endless_paintings.copy")
							.withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0x8CD6F0))));
		} else {
			tooltipComponents.add(Component.empty()
					.append(icon(ICON_ORIGINAL))
					.append(Component.literal(" "))
					.append(Component.translatable("tooltip.endless_paintings.original")
							.withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0x7CE08A))));
		}

		// 3. Author + Date on one clean museum-card row
		if (!data.authorName().isEmpty() || data.createdAtEpochSec() > 0L) {
			net.minecraft.network.chat.MutableComponent metaLine = Component.empty();
			if (!data.authorName().isEmpty()) {
				metaLine.append(icon(ICON_AUTHOR))
						.append(Component.literal(" "))
						.append(Component.literal(data.authorName()).withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0xE8D8BE)));
			}
			if (data.createdAtEpochSec() > 0L) {
				try {
					String dateStr = java.time.Instant.ofEpochSecond(data.createdAtEpochSec())
							.atZone(java.time.ZoneId.systemDefault())
							.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"));
					if (!data.authorName().isEmpty()) {
						metaLine.append(Component.literal("  •  ").withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0x6B6056)));
					}
					metaLine.append(Component.literal(dateStr).withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0x9A8F82)));
				} catch (java.time.DateTimeException ignored) {
				}
			}
			tooltipComponents.add(metaLine);
		}

		// 4. Dimensions + Frame badge
		net.minecraft.network.chat.MutableComponent sizeLine = Component.empty()
				.append(icon(ICON_SIZE))
				.append(Component.literal(" "))
				.append(Component.literal(
						data.widthBlocks() + "×" + data.heightBlocks()
								+ " (" + data.effectivePixelWidth() + "×" + data.effectivePixelHeight() + ")"
				).withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0xB0A496)));
		sizeLine.append(Component.literal("  •  ").withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0x6B6056)))
				.append(icon(ICON_FRAME))
				.append(Component.literal(" "))
				.append(Component.translatable(data.frameStyle().translationKey())
						.withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0xE8C872)));
		tooltipComponents.add(sizeLine);

		if (!data.hasValidHash()) {
			tooltipComponents.add(Component.translatable("tooltip.endless_paintings.missing_image").withStyle(ChatFormatting.RED));
		}
	}
}
