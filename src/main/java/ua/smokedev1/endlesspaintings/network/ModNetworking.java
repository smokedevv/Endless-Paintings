package ua.smokedev1.endlesspaintings.network;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.block.EaselBlockEntity;
import ua.smokedev1.endlesspaintings.config.ServerConfig;
import ua.smokedev1.endlesspaintings.data.EaselAccessMode;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.FrameStyle;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.data.PaintingSize;
import ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder;
import ua.smokedev1.endlesspaintings.image.WorldImageStorage;
import ua.smokedev1.endlesspaintings.menu.EaselMenu;
import ua.smokedev1.endlesspaintings.network.payload.*;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Registers all C2S & S2C payloads for the Paint Studio, Easel privacy/draft sync,
 * Admin Gallery, and flow-controlled S2C painting image streaming.
 */
public final class ModNetworking {
	private static volatile ImageTransferManager transferManager;
	private static volatile ExecutorService diskIoExecutor;
	private static final AtomicBoolean TRANSFER_TICK_IN_FLIGHT = new AtomicBoolean(false);
	private static final Map<UUID, Long> LAST_DRAFT_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_FINISH_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_ADMIN_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_ACCESS_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_PAINT_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_ALBUM_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_PALETTE_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_IMAGE_REQ_MS = new ConcurrentHashMap<>();

	private ModNetworking() {
	}

	public static void init() {
		// C2S Payloads
		PayloadTypeRegistry.playC2S().register(SaveEaselDraftPayload.TYPE, SaveEaselDraftPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(FinishPaintingPayload.TYPE, FinishPaintingPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(UpdateEaselAccessPayload.TYPE, UpdateEaselAccessPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(AdminPaintingActionPayload.TYPE, AdminPaintingActionPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(RequestImagePayload.TYPE, RequestImagePayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(ImageChunkAckPayload.TYPE, ImageChunkAckPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(ua.smokedev1.endlesspaintings.network.payload.AdjustEaselPaintPayload.TYPE,
				ua.smokedev1.endlesspaintings.network.payload.AdjustEaselPaintPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(ua.smokedev1.endlesspaintings.network.payload.AlbumActionPayload.TYPE,
				ua.smokedev1.endlesspaintings.network.payload.AlbumActionPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(SyncPaletteItemPayload.TYPE, SyncPaletteItemPayload.STREAM_CODEC);

		// S2C Payloads
		PayloadTypeRegistry.playS2C().register(EaselDraftSyncPayload.TYPE, EaselDraftSyncPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(OpenAdminGalleryPayload.TYPE, OpenAdminGalleryPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ImageChunkPayload.TYPE, ImageChunkPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ImageMissingPayload.TYPE, ImageMissingPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ImageStatusUpdatePayload.TYPE, ImageStatusUpdatePayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(SyncServerConfigPayload.TYPE, SyncServerConfigPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(RopeCutPayload.TYPE, RopeCutPayload.STREAM_CODEC);

		// Server Receivers
		ServerPlayNetworking.registerGlobalReceiver(SaveEaselDraftPayload.TYPE, ModNetworking::handleSaveDraft);
		ServerPlayNetworking.registerGlobalReceiver(FinishPaintingPayload.TYPE, ModNetworking::handleFinishPainting);
		ServerPlayNetworking.registerGlobalReceiver(UpdateEaselAccessPayload.TYPE, ModNetworking::handleUpdateAccess);
		ServerPlayNetworking.registerGlobalReceiver(AdminPaintingActionPayload.TYPE, ModNetworking::handleAdminAction);
		ServerPlayNetworking.registerGlobalReceiver(RequestImagePayload.TYPE, ModNetworking::handleRequestImage);
		ServerPlayNetworking.registerGlobalReceiver(ImageChunkAckPayload.TYPE, ModNetworking::handleChunkAck);
		ServerPlayNetworking.registerGlobalReceiver(ua.smokedev1.endlesspaintings.network.payload.AdjustEaselPaintPayload.TYPE,
				ModNetworking::handleAdjustPaint);
		ServerPlayNetworking.registerGlobalReceiver(ua.smokedev1.endlesspaintings.network.payload.AlbumActionPayload.TYPE,
				ModNetworking::handleAlbumAction);
		ServerPlayNetworking.registerGlobalReceiver(SyncPaletteItemPayload.TYPE, ModNetworking::handleSyncPaletteItem);

		ServerLifecycleEvents.SERVER_STARTED.register(ModNetworking::onServerStarted);
		ServerLifecycleEvents.SERVER_STOPPING.register(ModNetworking::onServerStopping);
		ServerTickEvents.END_SERVER_TICK.register(ModNetworking::onServerTick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
				sender.sendPacket(new SyncServerConfigPayload(EndlessPaintingsMod.getServerConfig().refundPaintOnUndo())));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID pid = handler.getPlayer().getUUID();
			LAST_DRAFT_MS.remove(pid);
			LAST_FINISH_MS.remove(pid);
			LAST_ADMIN_MS.remove(pid);
			LAST_ACCESS_MS.remove(pid);
			LAST_PAINT_MS.remove(pid);
			LAST_ALBUM_MS.remove(pid);
			LAST_PALETTE_MS.remove(pid);
			LAST_IMAGE_REQ_MS.remove(pid);
			ImageTransferManager tm = transferManager;
			ExecutorService io = diskIoExecutor;
			if (tm != null) {
				if (io != null) {
					submitIo(io, () -> tm.onPlayerDisconnect(pid));
				} else {
					tm.onPlayerDisconnect(pid);
				}
			}
		});
	}

	public static void sendDraftToPlayer(ServerPlayer player, EaselBlockEntity easel) {
		EaselBlockEntity base = easel.resolveLower();
		if (base == null) return;
		if (base.canAccess(player)) {
			ServerPlayNetworking.send(player, new EaselDraftSyncPayload(
					base.getBlockPos(), (byte) base.getDraftSize().ordinal(), base.getDraftPngBytes()));
		} else {
			ServerPlayNetworking.send(player, new EaselDraftSyncPayload(
					base.getBlockPos(), (byte) 0, new byte[0]));
		}
	}

	public static void broadcastDraftPrivacyAware(MinecraftServer server, EaselBlockEntity easel) {
		EaselBlockEntity base = easel.resolveLower();
		if (base == null || base.getLevel() == null) return;
		BlockPos pos = base.getBlockPos();
		byte sizeIdx = (byte) base.getDraftSize().ordinal();
		byte[] bytes = base.getDraftPngBytes();

		for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
			if (viewer.level() != base.getLevel()) continue;
			if (viewer.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 96.0 * 96.0) continue;
			if (base.canAccess(viewer)) {
				ServerPlayNetworking.send(viewer, new EaselDraftSyncPayload(pos, sizeIdx, bytes));
			} else {
				ServerPlayNetworking.send(viewer, new EaselDraftSyncPayload(pos, (byte) 0, new byte[0]));
			}
		}
	}

	public static void broadcastServerConfig(MinecraftServer server) {
		if (server == null) return;
		SyncServerConfigPayload payload = new SyncServerConfigPayload(EndlessPaintingsMod.getServerConfig().refundPaintOnUndo());
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(player, payload);
		}
	}

	public static void broadcastRopeCut(net.minecraft.world.level.Level level, BlockPos posA, BlockPos posB,
										net.minecraft.world.phys.Vec3 cutWorld, int rgb) {
		if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) return;
		RopeCutPayload payload = new RopeCutPayload(posA, posB, cutWorld.x, cutWorld.y, cutWorld.z, rgb);
		for (ServerPlayer viewer : serverLevel.players()) {
			if (viewer.distanceToSqr(cutWorld.x, cutWorld.y, cutWorld.z) <= 96.0 * 96.0) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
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
		TRANSFER_TICK_IN_FLIGHT.set(false);
		diskIoExecutor = new ThreadPoolExecutor(
				2, 2, 0L, TimeUnit.MILLISECONDS,
				new ArrayBlockingQueue<>(256),
				r -> {
					Thread t = new Thread(r, "endless-paintings-disk-io");
					t.setDaemon(true);
					return t;
				},
				new ThreadPoolExecutor.AbortPolicy()
		);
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
					if (p != null) ServerPlayNetworking.send(p, chunk);
				}),
				(uuid, missing) -> server.execute(() -> {
					ServerPlayer p = server.getPlayerList().getPlayer(uuid);
					if (p != null) ServerPlayNetworking.send(p, missing);
				}),
				System::currentTimeMillis
		);
	}

	private static void onServerStopping(MinecraftServer server) {
		TRANSFER_TICK_IN_FLIGHT.set(false);
		LAST_DRAFT_MS.clear();
		LAST_FINISH_MS.clear();
		LAST_ADMIN_MS.clear();
		LAST_ACCESS_MS.clear();
		LAST_PAINT_MS.clear();
		LAST_ALBUM_MS.clear();
		LAST_PALETTE_MS.clear();
		LAST_IMAGE_REQ_MS.clear();
		ImageTransferManager tm = transferManager;
		transferManager = null;
		if (tm != null) tm.clearAll();
		ExecutorService io = diskIoExecutor;
		diskIoExecutor = null;
		if (io != null) io.shutdownNow();
	}

	private static boolean submitIo(ExecutorService io, Runnable task) {
		try {
			io.execute(task);
			return true;
		} catch (java.util.concurrent.RejectedExecutionException e) {
			return false;
		}
	}

	private static boolean allowRateLimited(Map<UUID, Long> tracker, UUID playerUuid, long minIntervalMs) {
		long now = System.currentTimeMillis();
		Long prev = tracker.get(playerUuid);
		if (prev != null && now - prev < minIntervalMs) {
			return false;
		}
		tracker.put(playerUuid, now);
		return true;
	}

	private static void onServerTick(MinecraftServer server) {
		ImageTransferManager tm = transferManager;
		ExecutorService io = diskIoExecutor;
		if (tm != null && io != null && TRANSFER_TICK_IN_FLIGHT.compareAndSet(false, true)) {
			boolean queued = submitIo(io, () -> {
				try {
					tm.tick();
				} finally {
					TRANSFER_TICK_IN_FLIGHT.set(false);
				}
			});
			if (!queued) {
				TRANSFER_TICK_IN_FLIGHT.set(false);
			}
		}
	}

	public static void saveDraftToDiskAsync(UUID draftId, byte[] pngBytes) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		ExecutorService io = diskIoExecutor;
		if (storage == null || io == null || draftId == null || pngBytes == null || pngBytes.length == 0) return;
		long quota = EndlessPaintingsMod.getServerConfig().diskQuotaBytes();
		submitIo(io, () -> storage.storeDraft(draftId, pngBytes, quota));
	}

	public static void deleteDraftAsync(UUID draftId) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		ExecutorService io = diskIoExecutor;
		if (storage == null || io == null || draftId == null) return;
		submitIo(io, () -> storage.deleteDraft(draftId));
	}

	public static void loadUnfinishedDraftIntoEasel(MinecraftServer server, EaselBlockEntity easel,
													net.minecraft.world.item.ItemStack stack, long expectedGeneration) {
		EaselBlockEntity base = easel.resolveLower();
		if (base == null || base.getLevel() == null) return;
		PaintingData data = stack.get(ua.smokedev1.endlesspaintings.registry.ModDataComponents.PAINTING_DATA);
		UUID draftId = stack.get(ua.smokedev1.endlesspaintings.registry.ModDataComponents.DRAFT_ID);
		String legacyHash = (data != null && data.hasValidHash()) ? data.hash() : "";
		if (draftId == null && legacyHash.isEmpty()) return;

		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		ExecutorService io = diskIoExecutor;
		if (storage == null || io == null) return;

		PaintingSize size = (data != null)
				? PaintingSize.fromDimensions(data.widthBlocks(), data.heightBlocks()).orElse(PaintingSize.S2X2)
				: PaintingSize.S2X2;
		BlockPos pos = base.getBlockPos().immutable();
		var level = base.getLevel();

		submitIo(io, () -> {
			Optional<byte[]> loaded = draftId != null ? storage.readDraft(draftId) : Optional.empty();
			if (loaded.isEmpty() && !legacyHash.isEmpty()) {
				loaded = storage.readImage(legacyHash);
			}
			if (loaded.isEmpty() || loaded.get().length > SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES) return;
			byte[] bytes = loaded.get();
			server.execute(() -> {
				BlockEntity be = level.getBlockEntity(pos);
				if (be instanceof EaselBlockEntity current && !current.isRemoved()
						&& current.getInputGeneration() == expectedGeneration) {
					var inStack = current.getItem(EaselBlockEntity.SLOT_INPUT);
					if (inStack.is(ua.smokedev1.endlesspaintings.registry.ModItems.UNFINISHED_PAINTING)
							|| inStack.is(ua.smokedev1.endlesspaintings.registry.ModItems.CUSTOM_PAINTING)) {
						current.setDraft(size, bytes);
						broadcastDraftPrivacyAware(server, current);
					}
				}
			});
		});
	}

	private static void handleSaveDraft(SaveEaselDraftPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		MinecraftServer server = context.server();
		if (!allowRateLimited(LAST_DRAFT_MS, player.getUUID(), 200L)) {
			return;
		}
		if (!hasCreatePermission(player)) {
			return;
		}
		if (!(player.containerMenu instanceof EaselMenu menu)
				|| menu.containerId != payload.containerId()
				|| !menu.stillValid(player)) {
			return;
		}
		if (!menu.hasInputCanvas() && payload.pngBytes().length > 0) {
			return;
		}
		int sizeIdx = payload.sizeIndex();
		if (sizeIdx < 0 || sizeIdx >= PaintingSize.values().length) return;
		PaintingSize size = PaintingSize.values()[sizeIdx];
		BlockPos easelPos = menu.getEaselPos().immutable();
		net.minecraft.server.level.ServerLevel easelLevel = player.serverLevel();
		int containerId = menu.containerId;
		BlockEntity initialBe = easelLevel.getBlockEntity(easelPos);
		if (!(initialBe instanceof EaselBlockEntity initialEasel) || !initialEasel.canAccess(player)) {
			return;
		}
		long expectedGen = initialEasel.getInputGeneration();
		UUID playerUuid = player.getUUID();
		byte[] rawBytes = payload.pngBytes();

		ExecutorService io = diskIoExecutor;
		if (io == null) return;

		if (rawBytes.length == 0) {
			initialEasel.setDraft(size, new byte[0]);
			broadcastDraftPrivacyAware(server, initialEasel);
			return;
		}

		// Validate & clean-reencode WIP draft off main thread (ZERO disk writes while painting!)
		String authorName = player.getGameProfile().getName();
		submitIo(io, () -> {
			try {
				ImageValidatorAndEncoder.EncodedImage clean = ImageValidatorAndEncoder.validateAndEncode(
						rawBytes, 128, 128, 16_384L, 128, 3000);
				if (clean.pngBytes().length > SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES) return;
				int draftPainted = ImageValidatorAndEncoder.countPaintedPixels(clean.pngBytes());
				server.execute(() -> {
					ServerPlayer current = server.getPlayerList().getPlayer(playerUuid);
					if (current == null || current.level() != easelLevel) return;
					if (!(current.containerMenu instanceof EaselMenu currentMenu)
							|| currentMenu.containerId != containerId
							|| !currentMenu.stillValid(current)) {
						return;
					}
					BlockEntity be = easelLevel.getBlockEntity(easelPos);
					if (be instanceof EaselBlockEntity easel
							&& easel.stillValid(current)
							&& easel.getInputGeneration() == expectedGen
							&& !easel.getItem(EaselBlockEntity.SLOT_INPUT).isEmpty()) {
						easel.setDraft(size, clean.pngBytes());
						easel.ensureUnfinishedInputItem(size, playerUuid, authorName, clean.width(), clean.height(), draftPainted);
						broadcastDraftPrivacyAware(server, easel);
					}
				});
			} catch (Exception ignored) {
			}
		});
	}

	private static void handleFinishPainting(FinishPaintingPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		MinecraftServer server = context.server();
		if (!allowRateLimited(LAST_FINISH_MS, player.getUUID(), 750L)) {
			return;
		}
		if (!hasCreatePermission(player)) {
			player.displayClientMessage(Component.translatable("error.endless_paintings.no_permission").withStyle(ChatFormatting.RED), true);
			return;
		}
		if (!(player.containerMenu instanceof EaselMenu menu)
				|| menu.containerId != payload.containerId()
				|| !menu.stillValid(player)
				|| !menu.hasInputCanvas()
				|| !menu.isOutputEmpty()) {
			return;
		}
		int sizeIdx = payload.sizeIndex();
		if (sizeIdx < 0 || sizeIdx >= PaintingSize.values().length) return;

		BlockPos easelPos = menu.getEaselPos().immutable();
		net.minecraft.server.level.ServerLevel easelLevel = player.serverLevel();
		BlockEntity initialBe = easelLevel.getBlockEntity(easelPos);
		if (!(initialBe instanceof EaselBlockEntity initialEasel) || !initialEasel.stillValid(player)) {
			return;
		}
		long expectedGen = initialEasel.getInputGeneration();
		net.minecraft.world.item.ItemStack inputAtStart = initialEasel.getItem(EaselBlockEntity.SLOT_INPUT);
		PaintingData prevInputData = inputAtStart.get(ua.smokedev1.endlesspaintings.registry.ModDataComponents.PAINTING_DATA);
		FrameStyle validatedStyle = (prevInputData != null) ? prevInputData.frameStyle() : FrameStyle.FRAMELESS;

		PaintingSize size = PaintingSize.values()[sizeIdx];
		int containerId = menu.containerId;
		UUID playerUuid = player.getUUID();
		String playerName = player.getGameProfile().getName();
		String safeTitle = PaintingData.sanitizeText(payload.title(), PaintingData.MAX_TITLE_LENGTH);
		byte[] rawBytes = payload.pngBytes();

		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		ExecutorService io = diskIoExecutor;
		if (storage == null || io == null || rawBytes.length == 0) return;
		long diskQuota = EndlessPaintingsMod.getServerConfig().diskQuotaBytes();

		// Off-main-thread PNG validation, re-encoding, and deduplicated disk save
		submitIo(io, () -> {
			ImageValidatorAndEncoder.EncodedImage encoded;
			try {
				encoded = ImageValidatorAndEncoder.validateAndEncode(rawBytes, 128, 128, 16_384L, 128, 5000);
			} catch (Exception e) {
				return;
			}
			int paintedPixels = ImageValidatorAndEncoder.countPaintedPixels(encoded.pngBytes());
			WorldImageStorage.StoreResult storeResult;
			try {
				storeResult = storage.storeIfAbsentDetailed(encoded.sha256(), encoded.pngBytes(), encoded.width(), encoded.height(),
						playerUuid, playerName, diskQuota);
			} catch (Exception e) {
				EndlessPaintingsMod.LOGGER.warn("Failed to store hand-painted image: {}", e.getMessage());
				return;
			}

			Runnable rollbackCreated = () -> {
				if (storeResult == WorldImageStorage.StoreResult.CREATED) {
					submitIo(io, () -> storage.deleteImage(encoded.sha256()));
				}
			};

			server.execute(() -> {
				ServerPlayer current = server.getPlayerList().getPlayer(playerUuid);
				if (current == null || current.level() != easelLevel) {
					rollbackCreated.run();
					return;
				}
				if (storeResult == WorldImageStorage.StoreResult.QUOTA_EXCEEDED) {
					current.displayClientMessage(Component.translatable("error.endless_paintings.disk_full").withStyle(ChatFormatting.RED), true);
					return;
				}
				if (!(current.containerMenu instanceof EaselMenu currentMenu)
						|| currentMenu.containerId != containerId
						|| !currentMenu.stillValid(current)) {
					rollbackCreated.run();
					return;
				}
				BlockEntity be = easelLevel.getBlockEntity(easelPos);
				if (!(be instanceof EaselBlockEntity easel)
						|| !easel.stillValid(current)
						|| easel.getInputGeneration() != expectedGen) {
					rollbackCreated.run();
					return;
				}
				// Server-authoritative paint enforcement for Survival players without an infinite bucket
				if (!current.hasInfiniteMaterials() && !easel.isInfiniteBucket()) {
					int alreadyCovered = easel.getInitialInputPaintedPixels() + easel.getSessionSpentPaint();
					int shortfall = Math.max(0, paintedPixels - alreadyCovered);
					if (shortfall > 0) {
						if (easel.getPaintLevel() < shortfall) {
							rollbackCreated.run();
							current.displayClientMessage(Component.translatable(
									"gui.endless_paintings.copy_table.not_enough_paint", shortfall).withStyle(ChatFormatting.RED), true);
							return;
						}
						easel.adjustPaint(-shortfall);
					}
				}
				PaintingData data = new PaintingData(
						encoded.sha256(),
						size.width(),
						size.height(),
						FitMode.STRETCH,
						safeTitle,
						playerUuid,
						PaintingData.sanitizeText(playerName, PaintingData.MAX_AUTHOR_LENGTH),
						0.0F, 0.0F, 1.0F, 1.0F,
						validatedStyle,
						java.time.Instant.now().getEpochSecond(),
						false,
						encoded.width(),
						encoded.height(),
						paintedPixels
				);
				if (easel.applyPaintingResult(data)) {
					currentMenu.broadcastChanges();
					broadcastDraftPrivacyAware(server, easel);
					ua.smokedev1.endlesspaintings.registry.ModAdvancements.grant(current, "first_masterpiece");
					UUID owner = easel.getOwnerUuid();
					if (owner != null && !owner.equals(current.getUUID())) {
						ua.smokedev1.endlesspaintings.registry.ModAdvancements.grant(current, "collaboration");
					}
				} else {
					rollbackCreated.run();
				}
			});
		});
	}

	private static void handleUpdateAccess(UpdateEaselAccessPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		MinecraftServer server = context.server();
		if (!allowRateLimited(LAST_ACCESS_MS, player.getUUID(), 400L)) {
			return;
		}
		if (!(player.containerMenu instanceof EaselMenu menu)
				|| menu.containerId != payload.containerId()
				|| !menu.stillValid(player)) {
			return;
		}
		net.minecraft.server.level.ServerLevel easelLevel = player.serverLevel();
		BlockPos easelPos = menu.getEaselPos().immutable();
		BlockEntity be = easelLevel.getBlockEntity(easelPos);
		if (!(be instanceof EaselBlockEntity easel) || !easel.isOwnerOrOp(player)) {
			player.displayClientMessage(Component.translatable("error.endless_paintings.no_permission").withStyle(ChatFormatting.RED), true);
			return;
		}

		if (payload.action() == UpdateEaselAccessPayload.ACTION_SET_MODE) {
			EaselAccessMode nextMode = EaselAccessMode.byOrdinalSafe(payload.accessModeIndex());
			if (easel.getAccessMode() != nextMode) {
				easel.setAccessMode(nextMode);
				broadcastDraftPrivacyAware(server, easel);
			}
		} else if (payload.action() == UpdateEaselAccessPayload.ACTION_ADD_TRUSTED) {
			String name = payload.targetName().trim();
			if (name.isEmpty()) return;
			ServerPlayer online = server.getPlayerList().getPlayerByName(name);
			if (online != null) {
				if (easel.addTrustedPlayer(online.getUUID(), online.getGameProfile().getName())) {
					broadcastDraftPrivacyAware(server, easel);
				}
			} else if (server.getProfileCache() != null) {
				// Non-blocking profile lookup to prevent main-thread watchdog freeze on Mojang API calls
				UUID requesterUuid = player.getUUID();
				server.getProfileCache().getAsync(name).thenAccept(optProfile -> server.execute(() -> {
					ServerPlayer current = server.getPlayerList().getPlayer(requesterUuid);
					if (current == null || current.level() != easelLevel) return;
					if (optProfile.isEmpty()) {
						current.displayClientMessage(Component.translatable("message.endless_paintings.player_not_found", name).withStyle(ChatFormatting.RED), true);
						return;
					}
					BlockEntity refreshed = easelLevel.getBlockEntity(easelPos);
					if (refreshed instanceof EaselBlockEntity currentEasel && currentEasel.isOwnerOrOp(current)) {
						GameProfile gp = optProfile.get();
						if (currentEasel.addTrustedPlayer(gp.getId(), gp.getName())) {
							broadcastDraftPrivacyAware(server, currentEasel);
						}
					}
				}));
			} else {
				player.displayClientMessage(Component.translatable("message.endless_paintings.player_not_found", name).withStyle(ChatFormatting.RED), true);
			}
		} else if (payload.action() == UpdateEaselAccessPayload.ACTION_REMOVE_TRUSTED) {
			if (easel.removeTrustedPlayer(payload.targetName())) {
				broadcastDraftPrivacyAware(server, easel);
			}
		}
	}

	public static void sendAdminGallery(ServerPlayer player) {
		if (!player.hasPermissions(EndlessPaintingsMod.getServerConfig().adminPermissionLevel())) {
			return;
		}
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage == null) return;
		WorldImageStorage.StorageSummary summary = storage.getSummary();
		java.util.List<OpenAdminGalleryPayload.Entry> entries = new java.util.ArrayList<>();
		for (String hash : summary.hashesNewestFirst()) {
			if (entries.size() >= OpenAdminGalleryPayload.MAX_ENTRIES) break;
			Optional<WorldImageStorage.ImageMeta> meta = storage.getMeta(hash);
			String author = meta.map(WorldImageStorage.ImageMeta::uploaderName).filter(n -> n != null && !n.isBlank()).orElse("Unknown");
			int w = meta.map(WorldImageStorage.ImageMeta::width).orElse(32);
			int h = meta.map(WorldImageStorage.ImageMeta::height).orElse(32);
			long size = meta.map(WorldImageStorage.ImageMeta::sizeBytes).orElse(0L);
			entries.add(new OpenAdminGalleryPayload.Entry(hash, author, w, h, size, storage.isBanned(hash)));
		}
		ServerPlayNetworking.send(player, new OpenAdminGalleryPayload(
				entries,
				summary.totalBytes(),
				EndlessPaintingsMod.getServerConfig().diskQuotaBytes()
		));
	}

	private static void handleAdminAction(AdminPaintingActionPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		MinecraftServer server = context.server();
		if (!allowRateLimited(LAST_ADMIN_MS, player.getUUID(), 200L)) {
			return;
		}
		if (!player.hasPermissions(EndlessPaintingsMod.getServerConfig().adminPermissionLevel())) {
			player.displayClientMessage(Component.translatable("error.endless_paintings.no_permission").withStyle(ChatFormatting.RED), true);
			return;
		}
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage == null) return;

		byte action = payload.action();
		String hash = payload.hash();
		if (action == AdminPaintingActionPayload.ACTION_REFRESH) {
			sendAdminGallery(player);
			return;
		}
		if (!PaintingData.isValidHash(hash)) return;

		if (action == AdminPaintingActionPayload.ACTION_BAN) {
			if (storage.ban(hash, "Admin GUI", player.getGameProfile().getName())) {
				broadcastImageStatus(server, hash, ImageStatusUpdatePayload.STATUS_BANNED);
			}
			sendAdminGallery(player);
		} else if (action == AdminPaintingActionPayload.ACTION_UNBAN) {
			if (storage.unban(hash)) {
				broadcastImageStatus(server, hash, ImageStatusUpdatePayload.STATUS_AVAILABLE);
			}
			sendAdminGallery(player);
		} else if (action == AdminPaintingActionPayload.ACTION_DELETE) {
			if (storage.deleteImage(hash)) {
				ImageTransferManager tm = transferManager;
				if (tm != null) tm.cancelHash(hash);
				ImageMissingPayload missing = new ImageMissingPayload(hash, ImageMissingPayload.REASON_NOT_FOUND);
				for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
					ServerPlayNetworking.send(viewer, missing);
				}
			}
			sendAdminGallery(player);
		} else if (action == AdminPaintingActionPayload.ACTION_GIVE_COPY) {
			Optional<WorldImageStorage.ImageMeta> meta = storage.getMeta(hash);
			int wPx = meta.map(WorldImageStorage.ImageMeta::width).orElse(64);
			int hPx = meta.map(WorldImageStorage.ImageMeta::height).orElse(64);
			int wBlk = Math.max(1, Math.min(4, Math.round(wPx / 32.0F)));
			int hBlk = Math.max(1, Math.min(4, Math.round(hPx / 32.0F)));
			String author = meta.map(WorldImageStorage.ImageMeta::uploaderName).orElse("Unknown");
			PaintingData data = PaintingData.sanitized(
					hash, wBlk, hBlk, FitMode.CONTAIN, "", PaintingData.UNKNOWN_AUTHOR, author,
					0.0F, 0.0F, 1.0F, 1.0F, FrameStyle.FRAMELESS
			);
			net.minecraft.world.item.ItemStack copy = new net.minecraft.world.item.ItemStack(ua.smokedev1.endlesspaintings.registry.ModItems.CUSTOM_PAINTING, 1);
			copy.set(ua.smokedev1.endlesspaintings.registry.ModDataComponents.PAINTING_DATA, data);
			if (!player.getInventory().add(copy)) {
				player.drop(copy, false);
			}
		}
	}

	private static void handleRequestImage(RequestImagePayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		String hash = payload.hash();
		if (!PaintingData.isValidHash(hash)) return;
		if (!allowRateLimited(LAST_IMAGE_REQ_MS, player.getUUID(), 40L)) return;
		ImageTransferManager tm = transferManager;
		ExecutorService io = diskIoExecutor;
		if (tm == null || io == null) return;
		UUID playerUuid = player.getUUID();
		submitIo(io, () -> tm.onRequestImage(playerUuid, hash));
	}

	private static void handleAdjustPaint(ua.smokedev1.endlesspaintings.network.payload.AdjustEaselPaintPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		int rawDelta = payload.delta();
		if (rawDelta == 0 || player.hasInfiniteMaterials() || player.isSpectator()) {
			return;
		}
		if (!allowRateLimited(LAST_PAINT_MS, player.getUUID(), 40L)) {
			return;
		}
		int clamped = net.minecraft.util.Mth.clamp(rawDelta, -1_000_000, 1_000_000);
		context.server().execute(() -> {
			if (!(player.containerMenu instanceof ua.smokedev1.endlesspaintings.menu.EaselMenu menu)) {
				return;
			}
			if (!menu.getEaselPos().equals(payload.easelPos()) || !menu.stillValid(player)) {
				return;
			}
			if (!(player.level().getBlockEntity(payload.easelPos()) instanceof EaselBlockEntity easel)) {
				return;
			}
			EaselBlockEntity base = easel.resolveLower();
			if (base == null || !base.canAccess(player) || base.isInfiniteBucket()) {
				return;
			}
			if (clamped < 0) {
				int spend = Math.min(-clamped, base.getPaintLevel());
				if (spend > 0) {
					int applied = -base.adjustPaint(-spend);
					if (applied > 0) {
						base.setSessionSpentPaint(base.getSessionSpentPaint() + applied);
					}
				}
			} else {
				if (!EndlessPaintingsMod.getServerConfig().refundPaintOnUndo()) {
					return;
				}
				// Anti-exploit: Undo refunds can never exceed paint actually spent on this easel session
				int maxRefund = base.getSessionSpentPaint();
				int refund = Math.min(clamped, maxRefund);
				if (refund > 0) {
					int applied = base.adjustPaint(refund);
					if (applied > 0) {
						base.setSessionSpentPaint(maxRefund - applied);
					}
				}
			}
		});
	}

	private static void handleChunkAck(ImageChunkAckPayload payload, ServerPlayNetworking.Context context) {
		ImageTransferManager tm = transferManager;
		ExecutorService io = diskIoExecutor;
		if (tm == null || io == null || !PaintingData.isValidHash(payload.hash())) return;
		UUID pid = context.player().getUUID();
		String hash = payload.hash();
		int ackIdx = payload.ackedChunkIndex();
		submitIo(io, () -> tm.onChunkAck(pid, hash, ackIdx));
	}

	private static void handleAlbumAction(ua.smokedev1.endlesspaintings.network.payload.AlbumActionPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		if (player.isDeadOrDying() || !player.isAlive() || player.isSpectator()) return;
		if (!allowRateLimited(LAST_ALBUM_MS, player.getUUID(), 200L)) return;
		net.minecraft.world.InteractionHand hand = payload.handOrdinal() == 1
				? net.minecraft.world.InteractionHand.OFF_HAND
				: net.minecraft.world.InteractionHand.MAIN_HAND;
		net.minecraft.world.item.ItemStack stack = player.getItemInHand(hand);
		if (!stack.is(ua.smokedev1.endlesspaintings.registry.ModItems.ARTIST_ALBUM) || stack.getCount() != 1) {
			return;
		}
		ua.smokedev1.endlesspaintings.data.AlbumData album = ua.smokedev1.endlesspaintings.item.AlbumItem.getData(stack);
		if (album.signed()) {
			return; // Signed albums are immutable!
		}
		if (payload.action() == ua.smokedev1.endlesspaintings.network.payload.AlbumActionPayload.ACTION_SIGN) {
			stack.set(ua.smokedev1.endlesspaintings.registry.ModDataComponents.ALBUM_DATA,
					album.withSigned(payload.title(), player.getUUID(), player.getGameProfile().getName()));
			player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.BOOK_PUT,
					net.minecraft.sounds.SoundSource.PLAYERS, 0.9F, 1.0F);
			ua.smokedev1.endlesspaintings.registry.ModAdvancements.grant(player, "album_publisher");
		} else if (payload.action() == ua.smokedev1.endlesspaintings.network.payload.AlbumActionPayload.ACTION_EXTRACT) {
			int idx = payload.index();
			if (idx < 0 || idx >= album.paintings().size()) {
				return;
			}
			PaintingData extracted = album.paintings().get(idx);
			stack.set(ua.smokedev1.endlesspaintings.registry.ModDataComponents.ALBUM_DATA, album.withRemoved(idx));
			net.minecraft.world.item.ItemStack paintingStack = new net.minecraft.world.item.ItemStack(
					ua.smokedev1.endlesspaintings.registry.ModItems.CUSTOM_PAINTING, 1);
			paintingStack.set(ua.smokedev1.endlesspaintings.registry.ModDataComponents.PAINTING_DATA, extracted);
			if (!player.getInventory().add(paintingStack)) {
				player.drop(paintingStack, false);
			}
			player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN,
					net.minecraft.sounds.SoundSource.PLAYERS, 0.85F, 1.0F);
		}
	}

	private static void handleSyncPaletteItem(SyncPaletteItemPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		if (player.isDeadOrDying() || !player.isAlive() || player.isSpectator()) return;
		if (!allowRateLimited(LAST_PALETTE_MS, player.getUUID(), 200L)) return;
		var palette = payload.palette();
		context.server().execute(() -> {
			// Prefer an empty Artist's Palette first so exporting doesn't overwrite another saved palette
			net.minecraft.world.item.ItemStack target = net.minecraft.world.item.ItemStack.EMPTY;
			net.minecraft.world.item.ItemStack fallbackFilled = net.minecraft.world.item.ItemStack.EMPTY;
			var inv = player.getInventory();
			net.minecraft.world.item.ItemStack[] hands = {player.getMainHandItem(), player.getOffhandItem()};
			for (var s : hands) {
				if (s.is(ua.smokedev1.endlesspaintings.registry.ModItems.ARTIST_PALETTE) && s.getCount() == 1) {
					if (ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.getData(s).isEmpty()) {
						target = s;
						break;
					} else if (fallbackFilled.isEmpty()) {
						fallbackFilled = s;
					}
				}
			}
			if (target.isEmpty()) {
				for (int i = 0; i < inv.getContainerSize(); i++) {
					var s = inv.getItem(i);
					if (s.is(ua.smokedev1.endlesspaintings.registry.ModItems.ARTIST_PALETTE) && s.getCount() == 1) {
						if (ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.getData(s).isEmpty()) {
							target = s;
							break;
						} else if (fallbackFilled.isEmpty()) {
							fallbackFilled = s;
						}
					}
				}
			}
			if (target.isEmpty()) {
				target = fallbackFilled;
			}
			if (target.isEmpty()) {
				player.displayClientMessage(Component.translatable("message.endless_paintings.palette_need_item")
						.withStyle(ChatFormatting.RED), true);
				return;
			}
			ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.setData(target, palette);
			player.containerMenu.broadcastChanges();
			player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.DYE_USE,
					net.minecraft.sounds.SoundSource.PLAYERS, 0.85F, 1.15F);
			player.displayClientMessage(Component.translatable("message.endless_paintings.palette_saved_to_item",
					ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.displayPaletteName(palette), palette.colors().size())
					.withStyle(ChatFormatting.GOLD), true);
		});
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
