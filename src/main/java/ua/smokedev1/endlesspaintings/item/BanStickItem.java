package ua.smokedev1.endlesspaintings.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.image.WorldImageStorage;
import ua.smokedev1.endlesspaintings.network.ModNetworking;
import ua.smokedev1.endlesspaintings.network.payload.ImageStatusUpdatePayload;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;

import java.util.List;

/**
 * Operator-only moderation stick (obtainable only via /endlesspaintings banstick).
 * - Right-click on CustomPaintingEntity: bans (or unbans) its SHA-256 hash immediately across all clients.
 * - Shift + Right-click: toggles between BAN and UNBAN mode.
 * Server permission level is ALWAYS verified on use.
 */
public final class BanStickItem extends Item {
	public BanStickItem(Properties properties) {
		super(properties);
	}

	public static boolean isUnbanMode(ItemStack stack) {
		return Boolean.TRUE.equals(stack.get(ModDataComponents.BAN_STICK_UNBAN_MODE));
	}

	public static boolean toggleMode(ItemStack stack, Player player) {
		boolean nextUnban = !isUnbanMode(stack);
		stack.set(ModDataComponents.BAN_STICK_UNBAN_MODE, nextUnban);
		player.level().playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.6F, nextUnban ? 1.25F : 0.85F);
		Component msg = nextUnban
				? Component.translatable("message.endless_paintings.ban_stick.mode_unban").withStyle(ChatFormatting.GREEN)
				: Component.translatable("message.endless_paintings.ban_stick.mode_ban").withStyle(ChatFormatting.RED);
		player.displayClientMessage(msg, true);
		return nextUnban;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!player.isShiftKeyDown()) {
			return InteractionResultHolder.pass(stack);
		}
		if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
			if (!serverPlayer.hasPermissions(EndlessPaintingsMod.getServerConfig().adminPermissionLevel())) {
				serverPlayer.displayClientMessage(Component.translatable("error.endless_paintings.no_permission").withStyle(ChatFormatting.RED), true);
				return InteractionResultHolder.fail(stack);
			}
			toggleMode(stack, serverPlayer);
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
	}

	public static boolean applyToHash(ServerPlayer player, ItemStack stack, String hash) {
		if (!player.hasPermissions(EndlessPaintingsMod.getServerConfig().adminPermissionLevel())) {
			player.displayClientMessage(Component.translatable("error.endless_paintings.no_permission").withStyle(ChatFormatting.RED), true);
			return false;
		}
		if (!PaintingData.isValidHash(hash)) {
			player.displayClientMessage(Component.translatable("tooltip.endless_paintings.missing_image").withStyle(ChatFormatting.YELLOW), true);
			return false;
		}
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage == null) {
			return false;
		}

		String shortHash = hash.substring(0, 12);
		if (isUnbanMode(stack)) {
			boolean removed = storage.unban(hash);
			if (removed) {
				ModNetworking.broadcastImageStatus(player.server, hash, ImageStatusUpdatePayload.STATUS_AVAILABLE);
				player.displayClientMessage(Component.translatable("message.endless_paintings.ban_stick.unbanned", shortHash).withStyle(ChatFormatting.GREEN), true);
			} else {
				player.displayClientMessage(Component.translatable("message.endless_paintings.ban_stick.not_banned", shortHash).withStyle(ChatFormatting.YELLOW), true);
			}
		} else {
			storage.ban(hash, "Ban Stick", player.getGameProfile().getName());
			ModNetworking.broadcastImageStatus(player.server, hash, ImageStatusUpdatePayload.STATUS_BANNED);
			player.displayClientMessage(Component.translatable("message.endless_paintings.ban_stick.banned", shortHash).withStyle(ChatFormatting.RED), true);
		}
		return true;
	}

	@Override
	public boolean isFoil(ItemStack stack) {
		return isUnbanMode(stack);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
		boolean unban = isUnbanMode(stack);
		tooltipComponents.add(unban
				? Component.translatable("tooltip.endless_paintings.ban_stick.mode_unban").withStyle(ChatFormatting.GREEN)
				: Component.translatable("tooltip.endless_paintings.ban_stick.mode_ban").withStyle(ChatFormatting.RED));
		tooltipComponents.add(Component.translatable("tooltip.endless_paintings.ban_stick.hint_use").withStyle(ChatFormatting.GRAY));
		tooltipComponents.add(Component.translatable("tooltip.endless_paintings.ban_stick.hint_toggle").withStyle(ChatFormatting.DARK_GRAY));
	}
}
