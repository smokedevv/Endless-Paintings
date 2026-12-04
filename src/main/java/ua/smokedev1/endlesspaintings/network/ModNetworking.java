package ua.smokedev1.endlesspaintings.network;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.block.EaselBlockEntity;
import ua.smokedev1.endlesspaintings.config.ServerConfig;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.data.PaintingSize;
import ua.smokedev1.endlesspaintings.image.ImagePipelineService;
import ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder;
import ua.smokedev1.endlesspaintings.image.PinnedHttpsClient;
import ua.smokedev1.endlesspaintings.image.WorldImageStorage;
import ua.smokedev1.endlesspaintings.menu.EaselMenu;
import ua.smokedev1.endlesspaintings.network.payload.ApplyPaintingPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageChunkAckPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageChunkPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageMissingPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageStatusUpdatePayload;
import ua.smokedev1.endlesspaintings.network.payload.PreviewResultPayload;
import ua.smokedev1.endlesspaintings.network.payload.RequestImagePayload;
import ua.smokedev1.endlesspaintings.network.payload.RequestPreviewPayload;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Registers all C2S & S2C payloads and handles server-side validation,
 * off-main-thread disk/network work, flow-controlled image streaming, and disconnect cleanup.
 */
public final class ModNetworking {
	private static final PreviewTokenManager TOKEN_MANAGER = new PreviewTokenManager();
	private static volatile ImagePipelineService pipelineService;
	private static volatile ImageTransferManager transferManager;
	private static volatile ExecutorService diskIoExecutor;
	private static final java.util.concurrent.atomic.AtomicBoolean TRANSFER_TICK_IN_FLIGHT = new java.util.concurrent.atomic.AtomicBoolean(false);
	private static int purgeTickCounter = 0;

	private ModNetworking() {
	}

	public static void init() {
		// Register C2S payloads
		PayloadTypeRegistry.playC2S().register(RequestPreviewPayload.TYPE, RequestPreviewPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(ApplyPaintingPayload.TYPE, ApplyPaintingPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(RequestImagePayload.TYPE, RequestImagePayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(ImageChunkAckPayload.TYPE, ImageChunkAckPayload.STREAM_CODEC);

		// Register S2C payloads
		PayloadTypeRegistry.playS2C().register(PreviewResultPayload.TYPE, PreviewResultPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ImageChunkPayload.TYPE, ImageChunkPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ImageMissingPayload.TYPE, ImageMissingPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ImageStatusUpdatePayload.TYPE, ImageStatusUpdatePayload.STREAM_CODEC);

		// Register server receivers
		ServerPlayNetworking.registerGlobalReceiver(RequestPreviewPayload.TYPE, ModNetworking::handleRequestPreview);
		ServerPlayNetworking.registerGlobalReceiver(ApplyPaintingPayload.TYPE, ModNetworking::handleApplyPainting);
		ServerPlayNetworking.registerGlobalReceiver(RequestImagePayload.TYPE, ModNetworking::handleRequestImage);
		ServerPlayNetworking.registerGlobalReceiver(ImageChunkAckPayload.TYPE, ModNetworking::handleChunkAck);

		ServerLifecycleEvents.SERVER_STARTED.register(ModNetworking::onServerStarted);
		ServerLifecycleEvents.SERVER_STOPPING.register(ModNetworking::onServerStopping);
		ServerTickEvents.END_SERVER_TICK.register(ModNetworking::onServerTick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID uuid = handler.getPlayer().getUUID();
			TOKEN_MANAGER.invalidateForPlayer(uuid);
			ImagePipelineService p = pipelineService;
			if (p != null) p.onPlayerDisconnect(uuid);
			ImageTransferManager tm = transferManager;
			if (tm != null) tm.onPlayerDisconnect(uuid);
		});
	}

	public static void invalidateTokensForPlayer(UUID playerUuid) {
		TOKEN_MANAGER.invalidateForPlayer(playerUuid);
	}

	public static void broadcastImageStatus(MinecraftServer server, String hash, byte status) {
		if (status == ImageStatusUpdatePayload.STATUS_BANNED) {
			ImageTransferManager tm = transferManager;
			if (tm != null) tm.cancelHash(hash);
		}
		ImageStatusUpdatePayload payload = new ImageStatusUpdatePayload(hash, status);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(player, payload);
		}
	}

	private static void onServerStarted(MinecraftServer server) {
		pipelineService = new ImagePipelineService(new PinnedHttpsClient(), EndlessPaintingsMod::getServerConfig);
		diskIoExecutor = Executors.newFixedThreadPool(2, r -> {
			Thread t = new Thread(r, "endless-paintings-disk-io");
			t.setDaemon(true);
			return t;
		});
		transferManager = new ImageTransferManager(
				hash -> {
					WorldImageStorage st = EndlessPaintingsMod.getWorldStorage();
					return st != null && st.isBanned(hash);
				},
				hash -> {
					WorldImageStorage st = EndlessPaintingsMod.getWorldStorage();
					return st != null && st.exists(hash);
				},
				hash -> {
					WorldImageStorage st = EndlessPaintingsMod.getWorldStorage();
					return st == null ? Optional.empty() : st.readImage(hash);
				},
				(uuid, chunk) -> server.execute(() -> {
					ServerPlayer p = server.getPlayerList().getPlayer(uuid);
					if (p != null) {
						ServerPlayNetworking.send(p, chunk);
					}
				}),
				(uuid, missing) -> server.execute(() -> {
					ServerPlayer p = server.getPlayerList().getPlayer(uuid);
					if (p != null) {
						ServerPlayNetworking.send(p, missing);
					}
				}),
				System::currentTimeMillis
		);
	}

	private static void onServerStopping(MinecraftServer server) {
		TOKEN_MANAGER.clear();
		ImagePipelineService p = pipelineService;
		pipelineService = null;
		if (p != null) p.shutdown();
		ImageTransferManager tm = transferManager;
		transferManager = null;
		if (tm != null) tm.clearAll();
		ExecutorService io = diskIoExecutor;
		diskIoExecutor = null;
		if (io != null) io.shutdownNow();
	}

	private static void onServerTick(MinecraftServer server) {
		ImageTransferManager tm = transferManager;
		ExecutorService io = diskIoExecutor;
		if (tm != null && io != null && TRANSFER_TICK_IN_FLIGHT.compareAndSet(false, true)) {
			io.execute(() -> {
				try {
					tm.tick();
				} finally {
					TRANSFER_TICK_IN_FLIGHT.set(false);
				}
			});
		}
		if (++purgeTickCounter >= 200) { // every 10 seconds
			purgeTickCounter = 0;
			TOKEN_MANAGER.purgeExpired();
		}
	}

	private static void handleRequestPreview(RequestPreviewPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		MinecraftServer server = context.server();

		if (!hasCreatePermission(player)) {
			ServerPlayNetworking.send(player, PreviewResultPayload.error(payload.seq(), "error.no_permission"));
			return;
		}
		if (!(player.containerMenu instanceof EaselMenu menu)
				|| menu.containerId != payload.containerId()
				|| !menu.stillValid(player)) {
			return; // Forged or stale packet outside open EaselMenu
		}

		ImagePipelineService svc = pipelineService;
		if (svc == null) {
			ServerPlayNetworking.send(player, PreviewResultPayload.error(payload.seq(), "error.server_busy"));
			return;
		}

		UUID playerUuid = player.getUUID();
		BlockPos easelPos = menu.getEaselPos().immutable();
		int containerId = menu.containerId;
		int seq = payload.seq();

		svc.submitPreview(playerUuid, payload.url()).thenAccept(result -> server.execute(() -> {
			ServerPlayer current = server.getPlayerList().getPlayer(playerUuid);
			if (current == null || !(current.containerMenu instanceof EaselMenu currentMenu)
					|| currentMenu.containerId != containerId
					|| !currentMenu.stillValid(current)) {
				return; // Player disconnected or closed menu while loading
			}
			if (!result.success() || result.image() == null) {
				ServerPlayNetworking.send(current, PreviewResultPayload.error(seq, result.errorKey()));
				return;
			}
			ImageValidatorAndEncoder.EncodedImage img = result.image();
			String token = TOKEN_MANAGER.issue(playerUuid, easelPos, containerId, img);
			ServerPlayNetworking.send(current, PreviewResultPayload.ok(seq, token, img.width(), img.height(), img.thumbnailPngBytes()));
		}));
	}

	private static void handleApplyPainting(ApplyPaintingPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		MinecraftServer server = context.server();

		if (!hasCreatePermission(player)) {
			ServerPlayNetworking.send(player, PreviewResultPayload.error(-1, "error.no_permission"));
			return;
		}
		if (!(player.containerMenu instanceof EaselMenu menu)
				|| menu.containerId != payload.containerId()
				|| !menu.stillValid(player)) {
			return;
		}
		if (!menu.hasInputCanvas() || !menu.isOutputEmpty()) {
			return;
		}

		int sizeIdx = payload.sizeIndex();
		int fitIdx = payload.fitModeIndex();
		if (sizeIdx < 0 || sizeIdx >= PaintingSize.values().length
				|| fitIdx < 0 || fitIdx >= FitMode.values().length) {
			return;
		}

		BlockPos easelPos = menu.getEaselPos().immutable();
		int containerId = menu.containerId;
		UUID playerUuid = player.getUUID();
		String playerName = player.getGameProfile().getName();

		// Atomic single-use token consumption BEFORE dispatching off-thread disk write (zero TOCTOU, zero double-apply!)
		Optional<PreviewTokenManager.TokenEntry> consumed = TOKEN_MANAGER.consumeIfValid(
				payload.token(), playerUuid, easelPos, containerId);
		if (consumed.isEmpty()) {
			ServerPlayNetworking.send(player, PreviewResultPayload.error(-1, "error.token_expired"));
			return;
		}

		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		ExecutorService io = diskIoExecutor;
		if (storage == null || io == null) {
			return;
		}

		ImageValidatorAndEncoder.EncodedImage encoded = consumed.get().image();
		PaintingSize size = PaintingSize.values()[sizeIdx];
		FitMode fitMode = FitMode.values()[fitIdx];
		String safeTitle = PaintingData.sanitizeText(payload.title(), PaintingData.MAX_TITLE_LENGTH);
		long diskQuota = EndlessPaintingsMod.getServerConfig().diskQuotaBytes();

		// Off-main-thread disk write (Golden Rule #4)
		io.execute(() -> {
			boolean stored;
			try {
				stored = storage.storeIfAbsent(encoded.sha256(), encoded.pngBytes(), encoded.width(), encoded.height(),
						playerUuid, playerName, diskQuota);
			} catch (Exception e) {
				EndlessPaintingsMod.LOGGER.warn("Failed to store painting {}: {}", encoded.sha256(), e.getMessage());
				server.execute(() -> {
					ServerPlayer p = server.getPlayerList().getPlayer(playerUuid);
					if (p != null) {
						ServerPlayNetworking.send(p, PreviewResultPayload.error(-1, "error.disk_full"));
					}
				});
				return;
			}

			server.execute(() -> {
				ServerPlayer current = server.getPlayerList().getPlayer(playerUuid);
				if (current == null) {
					return; // Player disconnected during disk write
				}
				if (!stored) {
					ServerPlayNetworking.send(current, PreviewResultPayload.error(-1, "error.disk_full"));
					return;
				}
				if (!(current.containerMenu instanceof EaselMenu currentMenu)
						|| currentMenu.containerId != containerId
						|| !currentMenu.stillValid(current)) {
					return; // Menu closed or easel broken during write
				}
				BlockEntity be = current.level().getBlockEntity(easelPos);
				if (!(be instanceof EaselBlockEntity easel) || !easel.stillValid(current)) {
					return;
				}
				float[] crop = PaintingData.sanitizeCrop(payload.cropU0(), payload.cropV0(), payload.cropU1(), payload.cropV1());
				PaintingData data = new PaintingData(
						encoded.sha256(),
						size.width(),
						size.height(),
						fitMode,
						safeTitle,
						playerUuid,
						PaintingData.sanitizeText(playerName, PaintingData.MAX_AUTHOR_LENGTH),
						crop[0], crop[1], crop[2], crop[3]
				);
				if (easel.applyPaintingResult(data)) {
					currentMenu.broadcastChanges();
				}
			});
		});
	}

	private static void handleRequestImage(RequestImagePayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		String hash = payload.hash();
		if (!PaintingData.isValidHash(hash)) {
			return;
		}
		ImageTransferManager tm = transferManager;
		ExecutorService io = diskIoExecutor;
		if (tm == null || io == null) {
			return;
		}
		UUID playerUuid = player.getUUID();
		// Execute image storage lookup & load off the main server thread (Golden Rule #4)
		io.execute(() -> tm.onRequestImage(playerUuid, hash));
	}

	private static void handleChunkAck(ImageChunkAckPayload payload, ServerPlayNetworking.Context context) {
		ImageTransferManager tm = transferManager;
		if (tm == null || !PaintingData.isValidHash(payload.hash())) {
			return;
		}
		tm.onChunkAck(context.player().getUUID(), payload.hash(), payload.ackedChunkIndex());
	}

	public static boolean hasCreatePermission(ServerPlayer player) {
		ServerConfig cfg = EndlessPaintingsMod.getServerConfig();
		return switch (cfg.createPermission()) {
			case ALL -> true;
			case OPERATORS -> player.hasPermissions(cfg.adminPermissionLevel());
			case CREATIVE_ONLY -> player.isCreative();
		};
	}
}
