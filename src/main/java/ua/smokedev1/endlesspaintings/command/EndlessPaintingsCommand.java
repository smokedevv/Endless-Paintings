package ua.smokedev1.endlesspaintings.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.config.ServerConfig;
import ua.smokedev1.endlesspaintings.image.WorldImageStorage;

import java.util.List;
import java.util.Optional;

public final class EndlessPaintingsCommand {
	private static final int PAGE_SIZE = 10;

	private EndlessPaintingsCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("endlesspaintings")
				.requires(src -> src.hasPermission(EndlessPaintingsMod.getServerConfig().adminPermissionLevel()))
				.executes(ctx -> openGui(ctx.getSource()))
				.then(Commands.literal("gui")
						.executes(ctx -> openGui(ctx.getSource())))
				.then(Commands.literal("list")
						.executes(ctx -> listImages(ctx.getSource(), 1, null))
						.then(Commands.argument("page", IntegerArgumentType.integer(1))
								.executes(ctx -> listImages(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "page"), null))))
				.then(Commands.literal("author")
						.then(Commands.argument("name", StringArgumentType.word())
								.executes(ctx -> listImages(ctx.getSource(), 1, StringArgumentType.getString(ctx, "name")))
								.then(Commands.argument("page", IntegerArgumentType.integer(1))
										.executes(ctx -> listImages(ctx.getSource(),
												IntegerArgumentType.getInteger(ctx, "page"),
												StringArgumentType.getString(ctx, "name"))))))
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
				.then(Commands.literal("prune-drafts")
						.then(Commands.argument("days", IntegerArgumentType.integer(1, 36_500))
								.executes(ctx -> pruneDrafts(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "days")))))
				.then(Commands.literal("reload")
						.executes(ctx -> reloadConfig(ctx.getSource())))
		);
	}

	private static int openGui(CommandSourceStack source) {
		if (source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
			ua.smokedev1.endlesspaintings.network.ModNetworking.sendAdminGallery(player);
			return 1;
		}
		return listImages(source, 1, null);
	}

	private static int listImages(CommandSourceStack source, int page, String authorFilter) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage == null) {
			source.sendFailure(Component.literal("World image storage is not initialized."));
			return 0;
		}
		WorldImageStorage.StorageSummary summary = storage.getSummary();
		long quota = EndlessPaintingsMod.getServerConfig().diskQuotaBytes();

		List<String> hashes = summary.hashesNewestFirst();
		if (authorFilter != null && !authorFilter.isBlank()) {
			String needle = authorFilter.trim().toLowerCase();
			hashes = hashes.stream()
					.filter(h -> storage.getMeta(h)
							.map(m -> m.uploaderName() != null && m.uploaderName().toLowerCase().contains(needle))
							.orElse(false))
					.toList();
		}

		int totalPages = Math.max(1, (hashes.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		int clampedPage = Math.min(page, totalPages);
		int start = (clampedPage - 1) * PAGE_SIZE;
		int end = Math.min(hashes.size(), start + PAGE_SIZE);

		String header = (authorFilter == null)
				? String.format("Endless Paintings (%d/%d): %d total, %s / %s used, %d banned",
						clampedPage, totalPages, summary.imageCount(),
						formatBytes(summary.totalBytes()), formatBytes(quota), summary.bannedCount())
				: String.format("Endless Paintings by '%s' (%d/%d): %d found",
						authorFilter, clampedPage, totalPages, hashes.size());
		source.sendSuccess(() -> Component.literal(header).withStyle(ChatFormatting.GOLD), false);

		if (hashes.isEmpty()) {
			source.sendSuccess(() -> Component.literal(" (none)").withStyle(ChatFormatting.GRAY), false);
			return 1;
		}

		for (int i = start; i < end; i++) {
			String hash = hashes.get(i);
			String shortHash = hash.substring(0, 12);
			Optional<WorldImageStorage.ImageMeta> meta = storage.getMeta(hash);
			String author = meta.map(WorldImageStorage.ImageMeta::uploaderName)
					.filter(n -> n != null && !n.isBlank())
					.orElse("Unknown");
			String dims = meta.map(m -> m.width() + "x" + m.height()).orElse("?");
			boolean banned = storage.isBanned(hash);

			MutableComponent line = Component.literal(" • ")
					.withStyle(ChatFormatting.DARK_GRAY)
					.append(Component.literal(shortHash)
							.withStyle(Style.EMPTY
									.withColor(banned ? ChatFormatting.RED : ChatFormatting.AQUA)
									.withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, hash))
									.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Click to copy SHA-256: " + hash)))))
					.append(Component.literal(" | " + author + " (" + dims + ") ").withStyle(ChatFormatting.WHITE));

			if (banned) {
				line.append(Component.literal("[BANNED] ").withStyle(ChatFormatting.RED));
			}

			line.append(Component.literal("[Info]")
					.withStyle(Style.EMPTY
							.withColor(ChatFormatting.YELLOW)
							.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/endlesspaintings info " + shortHash))
							.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Show details")))));

			line.append(Component.literal(" "));
			if (banned) {
				line.append(Component.literal("[Unban]")
						.withStyle(Style.EMPTY
								.withColor(ChatFormatting.GREEN)
								.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/endlesspaintings unban " + shortHash))
								.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Unban this painting (puts the command in chat; press Enter to confirm)")))));
			} else {
				line.append(Component.literal("[Ban]")
						.withStyle(Style.EMPTY
								.withColor(ChatFormatting.RED)
								.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/endlesspaintings ban " + shortHash))
								.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Ban this painting (puts the command in chat; press Enter to confirm)")))));
			}

			source.sendSuccess(() -> line, false);
		}

		if (totalPages > 1) {
			String baseCmd = (authorFilter == null)
					? "/endlesspaintings list "
					: "/endlesspaintings author " + authorFilter + " ";
			MutableComponent nav = Component.literal("Page " + clampedPage + "/" + totalPages + " ").withStyle(ChatFormatting.GRAY);
			if (clampedPage > 1) {
				nav.append(Component.literal("[← Prev] ")
						.withStyle(Style.EMPTY.withColor(ChatFormatting.YELLOW)
								.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, baseCmd + (clampedPage - 1)))));
			}
			if (clampedPage < totalPages) {
				nav.append(Component.literal("[Next →]")
						.withStyle(Style.EMPTY.withColor(ChatFormatting.YELLOW)
								.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, baseCmd + (clampedPage + 1)))));
			}
			source.sendSuccess(() -> nav, false);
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
		meta.ifPresent(m -> sb.append("Author: ").append(m.uploaderName())
				.append(", Dimensions: ").append(m.width()).append("x").append(m.height())
				.append(", Size: ").append(formatBytes(m.sizeBytes())).append("\n"));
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
		if (!ua.smokedev1.endlesspaintings.data.PaintingData.isValidHash(hash)) {
			source.sendFailure(Component.literal("Invalid SHA-256 hash: " + hashInput));
			return 0;
		}
		// The ban takes effect now, on the server thread, so ban/unban keep their order; only the save runs on the disk thread
		if (!storage.applyBan(hash, reason, source.getTextName())) {
			source.sendFailure(Component.literal("Invalid SHA-256 hash: " + hashInput));
			return 0;
		}
		ua.smokedev1.endlesspaintings.network.ModNetworking.broadcastImageStatus(
				source.getServer(), hash, ua.smokedev1.endlesspaintings.network.payload.ImageStatusUpdatePayload.STATUS_BANNED);
		ua.smokedev1.endlesspaintings.network.ModNetworking.saveBansLater(storage);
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
		if (!ua.smokedev1.endlesspaintings.data.PaintingData.isValidHash(hash)) {
			source.sendFailure(Component.literal("Hash was not banned or invalid: " + hashInput));
			return 0;
		}
		if (!storage.applyUnban(hash)) {
			source.sendFailure(Component.literal("Hash was not banned or invalid: " + hashInput));
			return 0;
		}
		ua.smokedev1.endlesspaintings.network.ModNetworking.broadcastImageStatus(
				source.getServer(), hash, ua.smokedev1.endlesspaintings.network.payload.ImageStatusUpdatePayload.STATUS_AVAILABLE);
		ua.smokedev1.endlesspaintings.network.ModNetworking.saveBansLater(storage);
		source.sendSuccess(() -> Component.literal("Unbanned painting hash " + hash.substring(0, 12) + "..."), true);
		return 1;
	}

	/** Deletes unfinished-painting drafts that no one has saved or opened for the given number of days. */
	private static int pruneDrafts(CommandSourceStack source, int days) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage == null) {
			source.sendFailure(Component.literal("World image storage is not initialized."));
			return 0;
		}
		var server = source.getServer();
		boolean queued = ua.smokedev1.endlesspaintings.network.ModNetworking.submitDiskTask(() -> {
			WorldImageStorage.PruneResult r = storage.pruneDrafts(java.util.concurrent.TimeUnit.DAYS.toMillis(days));
			server.execute(() -> source.sendSuccess(() -> Component.literal(String.format(
					"Pruned %d unfinished-painting drafts (%s) unused for over %d days.",
					r.files(), formatBytes(r.bytes()), days)), true));
		});
		if (!queued) {
			source.sendFailure(Component.literal("Disk thread is busy; try again in a moment."));
			return 0;
		}
		source.sendSuccess(() -> Component.literal("Pruning drafts older than " + days + " days..."), false);
		return 1;
	}

	private static int reloadConfig(CommandSourceStack source) {
		try {
			ServerConfig reloaded = ServerConfig.loadStrict(EndlessPaintingsMod.getServerConfigPath());
			EndlessPaintingsMod.setServerConfig(reloaded);
			ua.smokedev1.endlesspaintings.network.ModNetworking.broadcastServerConfig(source.getServer());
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
