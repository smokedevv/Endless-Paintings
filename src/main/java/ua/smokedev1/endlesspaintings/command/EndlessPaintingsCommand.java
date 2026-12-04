package ua.smokedev1.endlesspaintings.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.config.ServerConfig;
import ua.smokedev1.endlesspaintings.image.WorldImageStorage;
import ua.smokedev1.endlesspaintings.registry.ModItems;

import java.util.List;
import java.util.Optional;

public final class EndlessPaintingsCommand {
	private static final int PAGE_SIZE = 10;

	private EndlessPaintingsCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("endlesspaintings")
				.requires(src -> src.hasPermission(EndlessPaintingsMod.getServerConfig().adminPermissionLevel()))
				.then(Commands.literal("list")
						.executes(ctx -> listImages(ctx.getSource(), 1))
						.then(Commands.argument("page", IntegerArgumentType.integer(1))
								.executes(ctx -> listImages(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page")))))
				.then(Commands.literal("info")
						.then(Commands.argument("hash", StringArgumentType.word())
								.executes(ctx -> infoImage(ctx.getSource(), StringArgumentType.getString(ctx, "hash")))))
				.then(Commands.literal("ban")
						.then(Commands.argument("hash", StringArgumentType.word())
								.executes(ctx -> banImage(ctx.getSource(), StringArgumentType.getString(ctx, "hash"), ""))
								.then(Commands.argument("reason", StringArgumentType.greedyString())
										.executes(ctx -> banImage(ctx.getSource(),
												StringArgumentType.getString(ctx, "hash"),
												StringArgumentType.getString(ctx, "reason"))))))
				.then(Commands.literal("unban")
						.then(Commands.argument("hash", StringArgumentType.word())
								.executes(ctx -> unbanImage(ctx.getSource(), StringArgumentType.getString(ctx, "hash")))))
				.then(Commands.literal("reload")
						.executes(ctx -> reloadConfig(ctx.getSource())))
				.then(Commands.literal("banstick")
						.executes(ctx -> giveBanStick(ctx.getSource(), ctx.getSource().getPlayerOrException()))
						.then(Commands.argument("target", EntityArgument.player())
								.executes(ctx -> giveBanStick(ctx.getSource(), EntityArgument.getPlayer(ctx, "target")))))
		);
	}

	private static int giveBanStick(CommandSourceStack source, ServerPlayer target) {
		ItemStack stick = new ItemStack(ModItems.BAN_STICK, 1);
		if (!target.getInventory().add(stick)) {
			target.drop(stick, false);
		}
		source.sendSuccess(() -> Component.literal("Gave Ban Stick to " + target.getGameProfile().getName()), true);
		return 1;
	}

	private static int listImages(CommandSourceStack source, int page) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage == null) {
			source.sendFailure(Component.literal("World image storage is not initialized."));
			return 0;
		}
		WorldImageStorage.StorageSummary summary = storage.getSummary();
		long quota = EndlessPaintingsMod.getServerConfig().diskQuotaBytes();
		source.sendSuccess(() -> Component.literal(String.format(
				"Endless Paintings: %d images, %s / %s used, %d banned.",
				summary.imageCount(),
				formatBytes(summary.totalBytes()),
				formatBytes(quota),
				summary.bannedCount()
		)), false);

		List<String> hashes = summary.hashesNewestFirst();
		int totalPages = Math.max(1, (hashes.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		int clampedPage = Math.min(page, totalPages);
		int start = (clampedPage - 1) * PAGE_SIZE;
		int end = Math.min(hashes.size(), start + PAGE_SIZE);

		for (int i = start; i < end; i++) {
			String hash = hashes.get(i);
			String shortHash = hash.substring(0, 12);
			String status = storage.isBanned(hash) ? " [BANNED]" : "";
			Component line = Component.literal(" - " + shortHash + "..." + status)
					.withStyle(Style.EMPTY
							.withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, hash))
							.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Click to copy full SHA-256"))));
			source.sendSuccess(() -> line, false);
		}
		return 1;
	}

	private static int infoImage(CommandSourceStack source, String hashInput) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage == null) {
			source.sendFailure(Component.literal("World image storage is not initialized."));
			return 0;
		}
		Optional<String> resolved = storage.resolvePrefix(hashInput);
		if (resolved.isEmpty()) {
			source.sendFailure(Component.literal("Image hash not found or ambiguous: " + hashInput));
			return 0;
		}
		String hash = resolved.get();
		Optional<WorldImageStorage.ImageMeta> meta = storage.getMeta(hash);
		Optional<WorldImageStorage.BanEntry> ban = storage.getBanEntry(hash);

		StringBuilder sb = new StringBuilder();
		sb.append("Hash: ").append(hash).append("\n");
		sb.append("File on disk: ").append(storage.exists(hash)).append("\n");
		meta.ifPresent(m -> sb.append("Dimensions: ").append(m.width()).append("x").append(m.height())
				.append(", Size: ").append(formatBytes(m.sizeBytes()))
				.append(", Uploader: ").append(m.uploaderName()).append("\n"));
		if (ban.isPresent()) {
			sb.append("Status: BANNED by ").append(ban.get().bannedBy());
			if (!ban.get().reason().isEmpty()) {
				sb.append(" (").append(ban.get().reason()).append(")");
			}
		} else {
			sb.append("Status: ACTIVE");
		}
		source.sendSuccess(() -> Component.literal(sb.toString()), false);
		return 1;
	}

	private static int banImage(CommandSourceStack source, String hashInput, String reason) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage == null) {
			source.sendFailure(Component.literal("World image storage is not initialized."));
			return 0;
		}
		String hash = storage.resolvePrefix(hashInput).orElse(hashInput.toLowerCase());
		if (!storage.ban(hash, reason, source.getTextName())) {
			source.sendFailure(Component.literal("Invalid SHA-256 hash: " + hashInput));
			return 0;
		}
		ua.smokedev1.endlesspaintings.network.ModNetworking.broadcastImageStatus(
				source.getServer(), hash, ua.smokedev1.endlesspaintings.network.payload.ImageStatusUpdatePayload.STATUS_BANNED);
		source.sendSuccess(() -> Component.literal("Banned painting hash " + hash.substring(0, 12) + "..."), true);
		return 1;
	}

	private static int unbanImage(CommandSourceStack source, String hashInput) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage == null) {
			source.sendFailure(Component.literal("World image storage is not initialized."));
			return 0;
		}
		String hash = storage.resolvePrefix(hashInput).orElse(hashInput.toLowerCase());
		if (!storage.unban(hash)) {
			source.sendFailure(Component.literal("Hash was not banned or invalid: " + hashInput));
			return 0;
		}
		ua.smokedev1.endlesspaintings.network.ModNetworking.broadcastImageStatus(
				source.getServer(), hash, ua.smokedev1.endlesspaintings.network.payload.ImageStatusUpdatePayload.STATUS_AVAILABLE);
		source.sendSuccess(() -> Component.literal("Unbanned painting hash " + hash.substring(0, 12) + "..."), true);
		return 1;
	}

	private static int reloadConfig(CommandSourceStack source) {
		try {
			ServerConfig reloaded = ServerConfig.loadStrict(EndlessPaintingsMod.getServerConfigPath());
			EndlessPaintingsMod.setServerConfig(reloaded);
			source.sendSuccess(() -> Component.literal("Endless Paintings server config reloaded."), true);
			return 1;
		} catch (Exception e) {
			EndlessPaintingsMod.LOGGER.warn("Config reload rejected: {}", e.getMessage());
			source.sendFailure(Component.literal("Failed to reload config (keeping previous): " + e.getMessage()));
			return 0;
		}
	}

	private static String formatBytes(long bytes) {
		if (bytes < 1024) return bytes + " B";
		if (bytes < 1024 * 1024) return String.format("%.1f KiB", bytes / 1024.0);
		return String.format("%.2f MiB", bytes / (1024.0 * 1024.0));
	}
}
