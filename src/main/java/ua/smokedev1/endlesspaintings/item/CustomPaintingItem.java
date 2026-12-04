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
	public CustomPaintingItem(Properties properties) {
		super(properties);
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

		if (!data.title().isEmpty()) {
			tooltipComponents.add(Component.literal(data.title()).withStyle(ChatFormatting.GOLD));
		} else {
			tooltipComponents.add(Component.translatable("tooltip.endless_paintings.untitled").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		}

		if (!data.authorName().isEmpty()) {
			tooltipComponents.add(Component.translatable("tooltip.endless_paintings.author", data.authorName()).withStyle(ChatFormatting.GRAY));
		}

		tooltipComponents.add(Component.literal(
				data.widthBlocks() + "×" + data.heightBlocks()
						+ " (" + (data.widthBlocks() * 32) + "×" + (data.heightBlocks() * 32) + ")"
		).withStyle(ChatFormatting.DARK_GRAY));

		if (data.frameStyle() != ua.smokedev1.endlesspaintings.data.FrameStyle.OAK) {
			tooltipComponents.add(Component.translatable(
					"tooltip.endless_paintings.frame",
					Component.translatable(data.frameStyle().translationKey())
			).withStyle(ChatFormatting.YELLOW));
		}

		if (!data.hasValidHash()) {
			tooltipComponents.add(Component.translatable("tooltip.endless_paintings.missing_image").withStyle(ChatFormatting.RED));
		}
	}
}
