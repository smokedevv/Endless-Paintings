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
	private static final Map<UUID, Integer> SESSION_SPENT_PAINT = new ConcurrentHashMap<>();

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

		// S2C Payloads
		PayloadTypeRegistry.playS2C().register(EaselDraftSyncPayload.TYPE, EaselDraftSyncPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(OpenAdminGalleryPayload.TYPE, OpenAdminGalleryPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ImageChunkPayload.TYPE, ImageChunkPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ImageMissingPayload.TYPE, ImageMissingPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ImageStatusUpdatePayload.TYPE, ImageStatusUpdatePayload.STREAM_CODEC);

		// Server Receivers
		ServerPlayNetworking.registerGlobalReceiver(SaveEaselDraftPayload.TYPE, ModNetworking::handleSaveDraft);
		ServerPlayNetworking.registerGlobalReceiver(FinishPaintingPayload.TYPE, ModNetworking::handleFinishPainting);
		ServerPlayNetworking.registerGlobalReceiver(UpdateEaselAccessPayload.TYPE, ModNetworking::handleUpdateAccess);
		ServerPlayNetworking.registerGlobalReceiver(AdminPaintingActionPayload.TYPE, ModNetworking::handleAdminAction);
		ServerPlayNetworking.registerGlobalReceiver(RequestImagePayload.TYPE, ModNetworking::handleRequestImage);
		ServerPlayNetworking.registerGlobalReceiver(ImageChunkAckPayload.TYPE, ModNetworking::handleChunkAck);
		ServerPlayNetworking.registerGlobalReceiver(ua.smokedev1.endlesspaintings.network.payload.AdjustEaselPaintPayload.TYPE,
				ModNetworking::handleAdjustPaint);

		ServerLifecycleEvents.SERVER_STARTED.register(ModNetworking::onServerStarted);
		ServerLifecycleEvents.SERVER_STOPPING.register(ModNetworking::onServerStopping);
		ServerTickEvents.END_SERVER_TICK.register(ModNetworking::onServerTick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID pid = handler.getPlayer().getUUID();
			LAST_DRAFT_MS.remove(pid);
			LAST_FINISH_MS.remove(pid);
			LAST_ADMIN_MS.remove(pid);
			SESSION_SPENT_PAINT.remove(pid);
			ImageTransferManager tm = transferManager;
			if (tm != null) tm.onPlayerDisconnect(pid);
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
		diskIoExecutor = new ThreadPoolExecutor(
				2, 2, 0L, TimeUnit.MILLISECONDS,
				new ArrayBlockingQueue<>(64),
				r -> {
					Thread t = new Thread(r, "endless-paintings-disk-io");
					t.setDaemon(true);
					return t;
				},
				new ThreadPoolExecutor.DiscardPolicy()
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
		LAST_DRAFT_MS.clear();
		LAST_FINISH_MS.clear();
		LAST_ADMIN_MS.clear();
		ImageTransferManager tm = transferManager;
		transferManager = null;
		if (tm != null) tm.clearAll();
		ExecutorService io = diskIoExecutor;
		diskIoExecutor = null;
		if (io != null) io.shutdownNow();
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
			io.execute(() -> {
				try {
					tm.tick();
				} finally {
					TRANSFER_TICK_IN_FLIGHT.set(false);
				}
			});
		}
	}

	public static void saveDraftToDiskAsync(UUID draftId, byte[] pngBytes) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		ExecutorService io = diskIoExecutor;
		if (storage == null || io == null || draftId == null || pngBytes == null || pngBytes.length == 0) return;
		io.execute(() -> storage.storeDraft(draftId, pngBytes));
	}

	public static void deleteDraftAsync(UUID draftId) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		ExecutorService io = diskIoExecutor;
		if (storage == null || io == null || draftId == null) return;
		io.execute(() -> storage.deleteDraft(draftId));
	}

	public static void loadUnfinishedDraftIntoEasel(MinecraftServer server, EaselBlockEntity easel, net.minecraft.world.item.ItemStack stack) {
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

		io.execute(() -> {
			Optional<byte[]> loaded = draftId != null ? storage.readDraft(draftId) : Optional.empty();
			if (loaded.isEmpty() && !legacyHash.isEmpty()) {
				loaded = storage.readImage(legacyHash);
			}
			if (loaded.isEmpty() || loaded.get().length > SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES) return;
			byte[] bytes = loaded.get();
			server.execute(() -> {
				BlockEntity be = level.getBlockEntity(pos);
				if (be instanceof EaselBlockEntity current && !current.isRemoved()) {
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
		UUID playerUuid = player.getUUID();
		byte[] rawBytes = payload.pngBytes();

		ExecutorService io = diskIoExecutor;
		if (io == null) return;

		if (rawBytes.length == 0) {
			BlockEntity be = player.level().getBlockEntity(easelPos);
			if (be instanceof EaselBlockEntity easel && easel.canAccess(player)) {
				easel.setDraft(size, new byte[0]);
				broadcastDraftPrivacyAware(server, easel);
			}
			return;
		}

		// Validate & clean-reencode WIP draft off main thread (ZERO disk writes while painting!)
		String authorName = player.getGameProfile().getName();
		io.execute(() -> {
			try {
				ImageValidatorAndEncoder.EncodedImage clean = ImageValidatorAndEncoder.validateAndEncode(
						rawBytes, 128, 128, 16_384L, 128, 3000);
				if (clean.pngBytes().length > SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES) return;
				server.execute(() -> {
					ServerPlayer current = server.getPlayerList().getPlayer(playerUuid);
					if (current == null) return;
					BlockEntity be = current.level().getBlockEntity(easelPos);
					if (be instanceof EaselBlockEntity easel
							&& easel.canAccess(current)
							&& !easel.getItem(EaselBlockEntity.SLOT_INPUT).isEmpty()) {
						easel.setDraft(size, clean.pngBytes());
						easel.ensureUnfinishedInputItem(size, playerUuid, authorName);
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

		PaintingSize size = PaintingSize.values()[sizeIdx];
		// Newly finished paintings start FRAMELESS; players physically install crafted frames on hung paintings!
		FrameStyle validatedStyle = FrameStyle.FRAMELESS;
		BlockPos easelPos = menu.getEaselPos().immutable();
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
		io.execute(() -> {
			ImageValidatorAndEncoder.EncodedImage encoded;
			try {
				encoded = ImageValidatorAndEncoder.validateAndEncode(rawBytes, 128, 128, 16_384L, 128, 5000);
			} catch (Exception e) {
				return;
			}
			boolean stored;
			try {
				stored = storage.storeIfAbsent(encoded.sha256(), encoded.pngBytes(), encoded.width(), encoded.height(),
						playerUuid, playerName, diskQuota);
			} catch (Exception e) {
				EndlessPaintingsMod.LOGGER.warn("Failed to store hand-painted image: {}", e.getMessage());
				return;
			}

			server.execute(() -> {
				ServerPlayer current = server.getPlayerList().getPlayer(playerUuid);
				if (current == null) return;
				if (!stored) {
					current.displayClientMessage(Component.translatable("error.endless_paintings.disk_full").withStyle(ChatFormatting.RED), true);
					return;
				}
				if (!(current.containerMenu instanceof EaselMenu currentMenu)
						|| currentMenu.containerId != containerId
						|| !currentMenu.stillValid(current)) {
					return;
				}
				BlockEntity be = current.level().getBlockEntity(easelPos);
				if (!(be instanceof EaselBlockEntity easel) || !easel.stillValid(current)) {
					return;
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
						false
				);
				if (easel.applyPaintingResult(data)) {
					currentMenu.broadcastChanges();
					broadcastDraftPrivacyAware(server, easel);
					ua.smokedev1.endlesspaintings.registry.ModAdvancements.grant(current, "first_masterpiece");
					UUID owner = easel.getOwnerUuid();
					if (owner != null && !owner.equals(current.getUUID())) {
						ua.smokedev1.endlesspaintings.registry.ModAdvancements.grant(current, "collaboration");
					}
				}
			});
		});
	}

	private static void handleUpdateAccess(UpdateEaselAccessPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		MinecraftServer server = context.server();
		if (!(player.containerMenu instanceof EaselMenu menu)
				|| menu.containerId != payload.containerId()
				|| !menu.stillValid(player)) {
			return;
		}
		BlockEntity be = player.level().getBlockEntity(menu.getEaselPos());
		if (!(be instanceof EaselBlockEntity easel) || !easel.isOwnerOrOp(player)) {
			player.displayClientMessage(Component.translatable("error.endless_paintings.no_permission").withStyle(ChatFormatting.RED), true);
			return;
		}

		if (payload.action() == UpdateEaselAccessPayload.ACTION_SET_MODE) {
			easel.setAccessMode(EaselAccessMode.byOrdinalSafe(payload.accessModeIndex()));
			broadcastDraftPrivacyAware(server, easel);
		} else if (payload.action() == UpdateEaselAccessPayload.ACTION_ADD_TRUSTED) {
			String name = payload.targetName().trim();
			if (name.isEmpty()) return;
			ServerPlayer online = server.getPlayerList().getPlayerByName(name);
			UUID targetUuid = null;
			String resolvedName = name;
			if (online != null) {
				targetUuid = online.getUUID();
				resolvedName = online.getGameProfile().getName();
			} else if (server.getProfileCache() != null) {
				Optional<GameProfile> cached = server.getProfileCache().get(name);
				if (cached.isPresent()) {
					targetUuid = cached.get().getId();
					resolvedName = cached.get().getName();
				}
			}
			if (targetUuid == null) {
				player.displayClientMessage(Component.translatable("message.endless_paintings.player_not_found", name).withStyle(ChatFormatting.RED), true);
				return;
			}
			if (easel.addTrustedPlayer(targetUuid, resolvedName)) {
				broadcastDraftPrivacyAware(server, easel);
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
		ImageTransferManager tm = transferManager;
		ExecutorService io = diskIoExecutor;
		if (tm == null || io == null) return;
		UUID playerUuid = player.getUUID();
		io.execute(() -> tm.onRequestImage(playerUuid, hash));
	}

	private static void handleAdjustPaint(ua.smokedev1.endlesspaintings.network.payload.AdjustEaselPaintPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		int rawDelta = payload.delta();
		if (rawDelta == 0 || player.hasInfiniteMaterials()) {
			return;
		}
		int clamped = net.minecraft.util.Mth.clamp(rawDelta, -EaselBlockEntity.MAX_PAINT, EaselBlockEntity.MAX_PAINT);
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
			if (base == null || !base.canAccess(player)) {
				return;
			}
			UUID pid = player.getUUID();
			if (clamped < 0) {
				int spend = Math.min(-clamped, base.getPaintLevel());
				if (spend > 0) {
					base.adjustPaint(-spend);
					SESSION_SPENT_PAINT.merge(pid, spend, (a, b) -> Math.min(EaselBlockEntity.MAX_PAINT * 4, a + b));
				}
			} else {
				// Anti-exploit: Undo refunds can never exceed paint actually spent in this session
				int maxRefund = SESSION_SPENT_PAINT.getOrDefault(pid, 0);
				int refund = Math.min(clamped, maxRefund);
				if (refund > 0) {
					base.adjustPaint(refund);
					SESSION_SPENT_PAINT.put(pid, maxRefund - refund);
				}
			}
		});
	}

	private static void handleChunkAck(ImageChunkAckPayload payload, ServerPlayNetworking.Context context) {
		ImageTransferManager tm = transferManager;
		if (tm == null || !PaintingData.isValidHash(payload.hash())) return;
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
