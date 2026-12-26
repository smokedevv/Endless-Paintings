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
	private static final Map<UUID, Long> LAST_ALBUM_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_PALETTE_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_PLAQUE_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_TRACING_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_IMAGE_REQ_MS = new ConcurrentHashMap<>();
	private static final Map<UUID, int[]> EASEL_SYNC_REQ_WINDOW = new ConcurrentHashMap<>();
	/** Paint deltas are summed per player and applied once per tick instead of dropping fast packets. */
	private static final Map<UUID, PendingPaint> PENDING_PAINT = new ConcurrentHashMap<>();
	/** Latest draft save that arrived inside the rate-limit window; processed once the window has passed. */
	private static final Map<UUID, DraftJob> PENDING_DRAFTS = new ConcurrentHashMap<>();
	private static final long DRAFT_MIN_INTERVAL_MS = 200L;
	private static final int INDEX_FLUSH_INTERVAL_TICKS = 100;
	/** Drafts may use this much space beyond the global quota so a full gallery never discards work in progress. */
	private static final long DRAFT_QUOTA_HEADROOM_BYTES = 16L * 1024L * 1024L;
	private static int ticksSinceIndexFlush = 0;

	/** A paint delta for one canvas: {@code inputGen} is the easel's input generation when the delta was sent. */
	private record PendingPaint(BlockPos easelPos, long inputGen, int delta) {
	}

	/** {@code draftId} is the Unfinished Painting's draft at the time of the save, or null for a blank canvas. */
	private record DraftJob(UUID playerUuid, net.minecraft.server.level.ServerLevel level, BlockPos easelPos,
							long expectedGen, @org.jetbrains.annotations.Nullable UUID draftId, PaintingSize size, byte[] rawBytes, String authorName) {
	}

	private static final Map<UUID, int[]> CHUNK_ACK_WINDOW = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_PROFILE_LOOKUP_MS = new ConcurrentHashMap<>();
	private static final java.util.regex.Pattern PLAYER_NAME = java.util.regex.Pattern.compile("^[A-Za-z0-9_]{3,16}$");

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
		PayloadTypeRegistry.playC2S().register(ua.smokedev1.endlesspaintings.network.payload.RequestEaselSyncPayload.TYPE,
				ua.smokedev1.endlesspaintings.network.payload.RequestEaselSyncPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(ua.smokedev1.endlesspaintings.network.payload.TracingCreatePayload.TYPE,
				ua.smokedev1.endlesspaintings.network.payload.TracingCreatePayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(ua.smokedev1.endlesspaintings.network.payload.UpdateGalleryPlaquePayload.TYPE,
				ua.smokedev1.endlesspaintings.network.payload.UpdateGalleryPlaquePayload.STREAM_CODEC);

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
		ServerPlayNetworking.registerGlobalReceiver(ua.smokedev1.endlesspaintings.network.payload.RequestEaselSyncPayload.TYPE,
				ModNetworking::handleRequestEaselSync);
		ServerPlayNetworking.registerGlobalReceiver(ua.smokedev1.endlesspaintings.network.payload.TracingCreatePayload.TYPE,
				ModNetworking::handleTracingCreate);
		ServerPlayNetworking.registerGlobalReceiver(ua.smokedev1.endlesspaintings.network.payload.UpdateGalleryPlaquePayload.TYPE,
				ModNetworking::handleUpdateGalleryPlaque);

		ServerLifecycleEvents.SERVER_STARTED.register(ModNetworking::onServerStarted);
		ServerLifecycleEvents.SERVER_STOPPING.register(ModNetworking::onServerStopping);
		ServerTickEvents.END_SERVER_TICK.register(ModNetworking::onServerTick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
				sender.sendPacket(new SyncServerConfigPayload(
						EndlessPaintingsMod.getServerConfig().refundPaintOnUndo(),
						EndlessPaintingsMod.getServerConfig().maxTracingFileMb())));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID pid = handler.getPlayer().getUUID();
			LAST_DRAFT_MS.remove(pid);
			LAST_FINISH_MS.remove(pid);
			LAST_ADMIN_MS.remove(pid);
			LAST_ACCESS_MS.remove(pid);
			LAST_ALBUM_MS.remove(pid);
			LAST_PALETTE_MS.remove(pid);
			LAST_PLAQUE_MS.remove(pid);
			LAST_TRACING_MS.remove(pid);
			LAST_IMAGE_REQ_MS.remove(pid);
			EASEL_SYNC_REQ_WINDOW.remove(pid);
			CHUNK_ACK_WINDOW.remove(pid);
			LAST_PROFILE_LOOKUP_MS.remove(pid);
			PENDING_PAINT.remove(pid);
			PENDING_DRAFTS.remove(pid);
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
					base.getBlockPos(), (byte) base.getDraftSize().ordinal(), base.getDraftPngBytes(), base.getDisplayedArtworkHash()));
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
		String artworkHash = base.getDisplayedArtworkHash();
		base.markArtworkHashSent(artworkHash);

		for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
			if (viewer.level() != base.getLevel()) continue;
			if (viewer.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 96.0 * 96.0) continue;
			if (base.canAccess(viewer)) {
				ServerPlayNetworking.send(viewer, new EaselDraftSyncPayload(pos, sizeIdx, bytes, artworkHash));
			} else {
				ServerPlayNetworking.send(viewer, new EaselDraftSyncPayload(pos, (byte) 0, new byte[0]));
			}
		}
	}

	public static void broadcastServerConfig(MinecraftServer server) {
		if (server == null) return;
		ServerConfig cfg = EndlessPaintingsMod.getServerConfig();
		SyncServerConfigPayload payload = new SyncServerConfigPayload(cfg.refundPaintOnUndo(), cfg.maxTracingFileMb());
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
		ticksSinceIndexFlush = 0;
		int retentionDays = EndlessPaintingsMod.getServerConfig().draftRetentionDays();
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (retentionDays > 0 && storage != null) {
			submitIo(diskIoExecutor, () -> {
				WorldImageStorage.PruneResult r = storage.pruneDrafts(TimeUnit.DAYS.toMillis(retentionDays));
				if (r.files() > 0) {
					EndlessPaintingsMod.LOGGER.info("Pruned {} unfinished-painting drafts ({} bytes) unused for over {} days",
							r.files(), r.bytes(), retentionDays);
				}
			});
		}
	}

	private static void onServerStopping(MinecraftServer server) {
		// Apply work that was waiting for the next tick before the executor stops
		drainPendingPaint(server);
		for (DraftJob job : PENDING_DRAFTS.values()) {
			processDraftJob(server, job);
		}
		PENDING_DRAFTS.clear();
		TRANSFER_TICK_IN_FLIGHT.set(false);
		LAST_DRAFT_MS.clear();
		LAST_FINISH_MS.clear();
		LAST_ADMIN_MS.clear();
		LAST_ACCESS_MS.clear();
		LAST_ALBUM_MS.clear();
		LAST_PALETTE_MS.clear();
		LAST_PLAQUE_MS.clear();
		LAST_TRACING_MS.clear();
		LAST_IMAGE_REQ_MS.clear();
		ImageTransferManager tm = transferManager;
		transferManager = null;
		if (tm != null) tm.clearAll();
		ExecutorService io = diskIoExecutor;
		diskIoExecutor = null;
		if (io != null) {
			// Let queued draft writes finish instead of discarding them
			io.shutdown();
			try {
				if (!io.awaitTermination(10, TimeUnit.SECONDS)) {
					EndlessPaintingsMod.LOGGER.warn("Endless Paintings disk tasks did not finish within 10 s; remaining tasks dropped");
					io.shutdownNow();
				}
			} catch (InterruptedException e) {
				io.shutdownNow();
				Thread.currentThread().interrupt();
			}
			// Apply results (draft updates, finished paintings) that the drained tasks handed back to this thread
			try {
				for (int i = 0; i < 10_000 && server.pollTask(); i++) {
					// drain queued tasks
				}
			} catch (Exception e) {
				EndlessPaintingsMod.LOGGER.warn("Failed to apply pending Endless Paintings tasks on shutdown: {}", e.getMessage());
			}
		}
		EASEL_SYNC_REQ_WINDOW.clear();
		PENDING_PAINT.clear();
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage != null) storage.flushIndex();
	}

	/** Runs a task on the mod's disk thread. Returns false if the server is not running or the queue is full. */
	/** Saves the ban list on the disk thread, or right here if the disk queue is full, so a ban is never left unsaved. */
	public static void saveBansLater(WorldImageStorage storage) {
		if (!submitDiskTask(storage::flushBans)) {
			storage.flushBans();
		}
	}

	public static boolean submitDiskTask(Runnable task) {
		ExecutorService io = diskIoExecutor;
		return io != null && submitIo(io, task);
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
		drainPendingPaint(server);
		if (!PENDING_DRAFTS.isEmpty()) {
			long now = System.currentTimeMillis();
			for (Map.Entry<UUID, DraftJob> e : PENDING_DRAFTS.entrySet()) {
				Long last = LAST_DRAFT_MS.get(e.getKey());
				if (last == null || now - last >= DRAFT_MIN_INTERVAL_MS) {
					if (PENDING_DRAFTS.remove(e.getKey(), e.getValue())) {
						LAST_DRAFT_MS.put(e.getKey(), now);
						processDraftJob(server, e.getValue());
					}
				}
			}
		}
		if (++ticksSinceIndexFlush >= INDEX_FLUSH_INTERVAL_TICKS) {
			ticksSinceIndexFlush = 0;
			WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
			ExecutorService flushIo = diskIoExecutor;
			if (storage != null && flushIo != null) submitIo(flushIo, storage::flushIndex);
		}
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
		long quota = EndlessPaintingsMod.getServerConfig().diskQuotaBytes() + DRAFT_QUOTA_HEADROOM_BYTES;
		Runnable write = () -> {
			if (!storage.storeDraft(draftId, pngBytes, quota)) {
				EndlessPaintingsMod.LOGGER.warn("Could not save unfinished-painting draft {} ({} bytes): storage full or write error",
						draftId, pngBytes.length);
			}
		};
		if (!submitIo(io, write)) {
			// Queue full: write on this thread rather than lose the player's work
			write.run();
		}
	}

	private static void writeLateDraft(UUID draftId, byte[] pngBytes) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		ExecutorService io = diskIoExecutor;
		if (storage == null || io == null) return;
		long quota = EndlessPaintingsMod.getServerConfig().diskQuotaBytes() + DRAFT_QUOTA_HEADROOM_BYTES;
		submitIo(io, () -> storage.overwriteDraftIfExists(draftId, pngBytes, quota));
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

		Runnable load = () -> {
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
		};
		if (!submitIo(io, load)) {
			// Queue full: read on this thread. Skipping it would leave a blank canvas whose next save overwrites the draft.
			load.run();
		}
	}

	private static void handleSaveDraft(SaveEaselDraftPayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		MinecraftServer server = context.server();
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
		BlockPos easelPos = menu.getEaselPos().immutable();
		net.minecraft.server.level.ServerLevel easelLevel = player.serverLevel();
		BlockEntity initialBe = easelLevel.getBlockEntity(easelPos);
		if (!(initialBe instanceof EaselBlockEntity initialEasel) || !initialEasel.canAccess(player)) {
			return;
		}
		// Everything the apply step needs is captured now, while the menu is open, so a save sent just before
		// the screen closes is still applied (the canvas is identified by its input generation).
		UUID draftIdNow = initialEasel.getItem(EaselBlockEntity.SLOT_INPUT)
				.get(ua.smokedev1.endlesspaintings.registry.ModDataComponents.DRAFT_ID);
		DraftJob job = new DraftJob(player.getUUID(), easelLevel, easelPos, initialEasel.getInputGeneration(), draftIdNow,
				PaintingSize.values()[sizeIdx], payload.pngBytes(), player.getGameProfile().getName());
		if (!allowRateLimited(LAST_DRAFT_MS, player.getUUID(), DRAFT_MIN_INTERVAL_MS)) {
			// Keep only the newest save; the tick handler sends it once the window has passed
			PENDING_DRAFTS.put(player.getUUID(), job);
			return;
		}
		PENDING_DRAFTS.remove(player.getUUID());
		processDraftJob(server, job);
	}

	private static void processDraftJob(MinecraftServer server, DraftJob job) {
		if (job.rawBytes().length == 0) {
			BlockEntity be = job.level().getBlockEntity(job.easelPos());
			if (be instanceof EaselBlockEntity easel && easel.getInputGeneration() == job.expectedGen()) {
				easel.setDraft(job.size(), new byte[0]);
				broadcastDraftPrivacyAware(server, easel);
			}
			return;
		}
		ExecutorService io = diskIoExecutor;
		Runnable validate = () -> {
			ImageValidatorAndEncoder.EncodedImage clean;
			try {
				clean = ImageValidatorAndEncoder.validateAndEncode(job.rawBytes(), 128, 128, 16_384L, 128, 3000);
			} catch (java.util.concurrent.RejectedExecutionException e) {
				notifyPlayer(server, job.playerUuid(), "error.endless_paintings.server_busy");
				return;
			} catch (Exception e) {
				notifyPlayer(server, job.playerUuid(), "error.endless_paintings.draft_invalid");
				return;
			}
			if (clean.pngBytes().length > SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES) {
				notifyPlayer(server, job.playerUuid(), "error.endless_paintings.draft_too_large");
				return;
			}
			int draftPainted = ImageValidatorAndEncoder.countPaintedPixels(clean.pngBytes());
			server.execute(() -> {
				ServerPlayer current = server.getPlayerList().getPlayer(job.playerUuid());
				if (current == null || current.level() != job.level()) return;
				BlockEntity be = job.level().getBlockEntity(job.easelPos());
				// The menu may already be closed (final save on close); access, distance and canvas identity still apply
				if (be instanceof EaselBlockEntity easel
						&& easel.stillValid(current)
						&& easel.getInputGeneration() == job.expectedGen()
						&& !easel.getItem(EaselBlockEntity.SLOT_INPUT).isEmpty()) {
					easel.setDraft(job.size(), clean.pngBytes());
					easel.ensureUnfinishedInputItem(job.size(), job.playerUuid(), job.authorName(), clean.width(), clean.height(), draftPainted);
					broadcastDraftPrivacyAware(server, easel);
				} else if (job.draftId() != null
						&& !(be instanceof EaselBlockEntity e && job.draftId().equals(e.getActiveDraftId()))) {
					// The canvas was taken out before this save arrived (the client saves right before the click).
					// Its draft file was just written from the older in-memory copy: update it with these strokes.
					// The item's paint credit is not raised, so unpaid strokes are charged when it is finished.
					writeLateDraft(job.draftId(), clean.pngBytes());
				}
			});
		};
		if (io == null || !submitIo(io, validate)) {
			notifyPlayer(server, job.playerUuid(), "error.endless_paintings.server_busy");
		}
	}

	private static void notifyPlayer(MinecraftServer server, UUID playerUuid, String translationKey, Object... args) {
		server.execute(() -> {
			ServerPlayer p = server.getPlayerList().getPlayer(playerUuid);
			if (p != null) {
				p.displayClientMessage(Component.translatable(translationKey, args).withStyle(ChatFormatting.RED), true);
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
		long perPlayerQuota = EndlessPaintingsMod.getServerConfig().perPlayerQuotaBytes();

		// Off-main-thread PNG validation, re-encoding, and deduplicated disk save
		boolean queued = submitIo(io, () -> {
			ImageValidatorAndEncoder.EncodedImage encoded;
			try {
				encoded = ImageValidatorAndEncoder.validateAndEncode(rawBytes, 128, 128, 16_384L, 128, 5000);
			} catch (java.util.concurrent.RejectedExecutionException e) {
				notifyPlayer(server, playerUuid, "error.endless_paintings.server_busy");
				return;
			} catch (Exception e) {
				notifyPlayer(server, playerUuid, "error.endless_paintings.draft_invalid");
				return;
			}
			int paintedPixels = ImageValidatorAndEncoder.countPaintedPixels(encoded.pngBytes());
			WorldImageStorage.StoreResult storeResult;
			try {
				storeResult = storage.storeIfAbsentDetailed(encoded.sha256(), encoded.pngBytes(), encoded.width(), encoded.height(),
						playerUuid, playerName, diskQuota, perPlayerQuota);
			} catch (Exception e) {
				EndlessPaintingsMod.LOGGER.warn("Failed to store hand-painted image: {}", e.getMessage());
				notifyPlayer(server, playerUuid, "error.endless_paintings.save_failed");
				return;
			}

			Runnable rollbackCreated = () -> {
				if (storeResult == WorldImageStorage.StoreResult.CREATED) {
					String sha = encoded.sha256();
					if (!submitIo(io, () -> storage.rollbackCreated(sha))) {
						storage.rollbackCreated(sha);
					}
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
				if (storeResult == WorldImageStorage.StoreResult.PLAYER_QUOTA_EXCEEDED) {
					current.displayClientMessage(Component.translatable("error.endless_paintings.player_quota_full").withStyle(ChatFormatting.RED), true);
					return;
				}
				if (storeResult == WorldImageStorage.StoreResult.BANNED) {
					current.displayClientMessage(Component.translatable("error.endless_paintings.image_banned").withStyle(ChatFormatting.RED), true);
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
				// Apply paint the client already spent but that is still waiting for the tick, so it is not charged twice
				PendingPaint pendingPaint = PENDING_PAINT.remove(current.getUUID());
				if (pendingPaint != null) {
					applyPaintDelta(current, pendingPaint);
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
					if (storeResult == WorldImageStorage.StoreResult.CREATED) {
						String sha = encoded.sha256();
						if (!submitIo(io, () -> storage.commitCreated(sha))) {
							storage.commitCreated(sha);
						}
					}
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
		if (!queued) {
			player.displayClientMessage(Component.translatable("error.endless_paintings.server_busy").withStyle(ChatFormatting.RED), true);
		}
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
			if (!PLAYER_NAME.matcher(name).matches()) {
				player.displayClientMessage(Component.translatable("message.endless_paintings.player_not_found", name).withStyle(ChatFormatting.RED), true);
				return;
			}
			if (easel.getTrustedPlayers().size() >= EaselBlockEntity.MAX_TRUSTED_PLAYERS) return;
			ServerPlayer online = server.getPlayerList().getPlayerByName(name);
			if (online != null) {
				if (easel.addTrustedPlayer(online.getUUID(), online.getGameProfile().getName())) {
					broadcastDraftPrivacyAware(server, easel);
				}
			} else if (server.getProfileCache() != null) {
				// Offline names go to Mojang's API: at most one lookup per player every 5 s
				long now = System.currentTimeMillis();
				Long lastLookup = LAST_PROFILE_LOOKUP_MS.get(player.getUUID());
				if (lastLookup != null && now - lastLookup < 5000L) return;
				LAST_PROFILE_LOOKUP_MS.put(player.getUUID(), now);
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

		// Ban and unban take effect at once on the server thread (same order as /endlesspaintings ban/unban);
		// only the ban list save runs on the disk thread
		if (action == AdminPaintingActionPayload.ACTION_BAN || action == AdminPaintingActionPayload.ACTION_UNBAN) {
			boolean changed = action == AdminPaintingActionPayload.ACTION_BAN
					? storage.applyBan(hash, "Admin GUI", player.getGameProfile().getName())
					: storage.applyUnban(hash);
			if (changed) {
				broadcastImageStatus(server, hash, action == AdminPaintingActionPayload.ACTION_BAN
						? ImageStatusUpdatePayload.STATUS_BANNED : ImageStatusUpdatePayload.STATUS_AVAILABLE);
				saveBansLater(storage);
			}
			sendAdminGallery(player);
			return;
		}

		if (action == AdminPaintingActionPayload.ACTION_DELETE) {
			ExecutorService io = diskIoExecutor;
			if (io == null) return;
			UUID adminUuid = player.getUUID();
			// File and JSON writes run on the disk thread; results are applied back on the server thread
			boolean queued = submitIo(io, () -> {
				boolean changed = storage.deleteImage(hash);
				server.execute(() -> {
					if (changed) {
						ImageTransferManager tm = transferManager;
						if (tm != null) tm.cancelHash(hash);
						ImageMissingPayload missing = new ImageMissingPayload(hash, ImageMissingPayload.REASON_NOT_FOUND);
						for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
							ServerPlayNetworking.send(viewer, missing);
						}
					}
					ServerPlayer admin = server.getPlayerList().getPlayer(adminUuid);
					if (admin != null) sendAdminGallery(admin);
				});
			});
			if (!queued) {
				player.displayClientMessage(Component.translatable("error.endless_paintings.server_busy").withStyle(ChatFormatting.RED), true);
			}
		} else if (action == AdminPaintingActionPayload.ACTION_GIVE_COPY) {
			Optional<WorldImageStorage.ImageMeta> meta = storage.getMeta(hash);
			if (meta.isEmpty() && !storage.exists(hash)) {
				player.displayClientMessage(Component.translatable("error.endless_paintings.image_missing").withStyle(ChatFormatting.RED), true);
				return;
			}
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
		int clamped = net.minecraft.util.Mth.clamp(rawDelta, -1_000_000, 1_000_000);
		BlockPos pos = payload.easelPos().immutable();
		if (!player.level().isLoaded(pos) || !(player.level().getBlockEntity(pos) instanceof EaselBlockEntity easelNow)) {
			return;
		}
		long gen = easelNow.getInputGeneration();
		// Sum deltas and apply them once per tick: fast strokes and undo refunds are never dropped
		PENDING_PAINT.compute(player.getUUID(), (k, prev) -> {
			if (prev != null && prev.easelPos().equals(pos) && prev.inputGen() == gen) {
				long sum = (long) prev.delta() + clamped;
				return new PendingPaint(pos, gen, (int) Math.max(-1_000_000L, Math.min(1_000_000L, sum)));
			}
			if (prev != null) {
				context.server().execute(() -> applyPaintDelta(player, prev));
			}
			return new PendingPaint(pos, gen, clamped);
		});
	}

	private static void drainPendingPaint(MinecraftServer server) {
		if (PENDING_PAINT.isEmpty()) return;
		for (UUID pid : java.util.List.copyOf(PENDING_PAINT.keySet())) {
			PendingPaint pending = PENDING_PAINT.remove(pid);
			ServerPlayer player = server.getPlayerList().getPlayer(pid);
			if (pending != null && player != null && pending.delta() != 0) {
				applyPaintDelta(player, pending);
			}
		}
	}

	private static void applyPaintDelta(ServerPlayer player, PendingPaint pending) {
		BlockPos easelPos = pending.easelPos();
		int delta = pending.delta();
		if (player.hasInfiniteMaterials() || player.isSpectator()) return;
		// The menu may already be closed (the client flushes its last delta on close), so check the easel itself:
		// access and reach, as for opening it.
		if (!player.level().isLoaded(easelPos)
				|| !(player.level().getBlockEntity(easelPos) instanceof EaselBlockEntity easel)
				|| !easel.stillValid(player)) {
			return;
		}
		EaselBlockEntity base = easel.resolveLower();
		if (base == null || !base.canAccess(player) || base.isInfiniteBucket()) {
			return;
		}
		// Paint belongs to the canvas it was drawn on: once that canvas left the easel (or was finished),
		// don't take paint for it or credit it to the next canvas
		if (base.getInputGeneration() != pending.inputGen() || base.getItem(EaselBlockEntity.SLOT_INPUT).isEmpty()) {
			return;
		}
		if (delta < 0) {
			int spend = Math.min(-delta, base.getPaintLevel());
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
			int refund = Math.min(delta, maxRefund);
			if (refund > 0) {
				int applied = base.adjustPaint(refund);
				if (applied > 0) {
					base.setSessionSpentPaint(maxRefund - applied);
				}
			}
		}
	}

	private static void handleRequestEaselSync(ua.smokedev1.endlesspaintings.network.payload.RequestEaselSyncPayload payload,
											   ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		// At most 32 requests per 2 s window per player
		long nowWindow = System.currentTimeMillis() / 2000L;
		int[] window = EASEL_SYNC_REQ_WINDOW.computeIfAbsent(player.getUUID(), k -> new int[]{0, 0});
		if (window[0] != (int) nowWindow) {
			window[0] = (int) nowWindow;
			window[1] = 0;
		}
		if (++window[1] > 32) return;
		BlockPos pos = payload.easelPos();
		if (!player.level().isLoaded(pos)) return;
		if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 96.0 * 96.0) return;
		if (player.level().getBlockEntity(pos) instanceof EaselBlockEntity easel) {
			sendDraftToPlayer(player, easel);
		}
	}

	private static void handleChunkAck(ImageChunkAckPayload payload, ServerPlayNetworking.Context context) {
		ImageTransferManager tm = transferManager;
		ExecutorService io = diskIoExecutor;
		if (tm == null || io == null || !PaintingData.isValidHash(payload.hash())) return;
		UUID pid = context.player().getUUID();
		// A client acks about once per tick; cap at 80 per second so a flood can't fill the shared disk queue
		long nowWindow = System.currentTimeMillis() / 1000L;
		int[] window = CHUNK_ACK_WINDOW.computeIfAbsent(pid, k -> new int[]{0, 0});
		if (window[0] != (int) nowWindow) {
			window[0] = (int) nowWindow;
			window[1] = 0;
		}
		if (++window[1] > 80) return;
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

	private static void handleTracingCreate(ua.smokedev1.endlesspaintings.network.payload.TracingCreatePayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		MinecraftServer server = context.server();
		if (player.isDeadOrDying() || !player.isAlive() || player.isSpectator()) return;
		if (!allowRateLimited(LAST_TRACING_MS, player.getUUID(), 500L)) return;
		if (!hasCreatePermission(player)) {
			player.displayClientMessage(Component.translatable("error.endless_paintings.no_permission").withStyle(ChatFormatting.RED), true);
			return;
		}

		if (!(player.containerMenu instanceof ua.smokedev1.endlesspaintings.menu.TracingTableMenu menu)
				|| menu.containerId != payload.containerId()
				|| !menu.stillValid(player)) {
			return;
		}
		if (!menu.hasBlankCanvas() || !menu.isOutputEmpty()) {
			return;
		}

		var template = ua.smokedev1.endlesspaintings.data.TracingTemplateData.sanitized(
				payload.sizeIndex(), payload.width(), payload.height(), payload.palette(), payload.zoneIndices());

		// Guard against NBT bloat from high-entropy synthetic payloads
		byte[] compressedZones = ua.smokedev1.endlesspaintings.data.TracingTemplateData.compressZones(template.zoneIndices());
		if (compressedZones.length > ua.smokedev1.endlesspaintings.data.TracingTemplateData.MAX_SERIALIZED_ZONE_BYTES) {
			player.displayClientMessage(Component.translatable("error.endless_paintings.draft_too_large").withStyle(ChatFormatting.RED), true);
			return;
		}

		ExecutorService io = diskIoExecutor;
		if (io == null) return;
		int containerId = menu.containerId;
		UUID playerUuid = player.getUUID();
		String playerName = player.getGameProfile().getName();
		boolean writeToPalette = payload.writeToPalette();

		// Off-main-thread monochrome contour guide PNG rendering (never block server tick with ImageIO.write)
		boolean queued = submitIo(io, () -> {
			byte[] guidePng;
			try {
				java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(
						template.width(), template.height(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
				for (int y = 0; y < template.height(); y++) {
					for (int x = 0; x < template.width(); x++) {
						boolean edge = template.isZoneBoundary(x, y);
						img.setRGB(x, y, edge ? 0xFFC5B69D : 0xFFE8DFCE);
					}
				}
				java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream(4096);
				javax.imageio.ImageIO.write(img, "PNG", baos);
				guidePng = baos.toByteArray();
			} catch (Exception e) {
				return;
			}

			server.execute(() -> {
				ServerPlayer current = server.getPlayerList().getPlayer(playerUuid);
				if (current == null || current.isDeadOrDying() || !current.isAlive() || current.isSpectator()) return;
				if (!(current.containerMenu instanceof ua.smokedev1.endlesspaintings.menu.TracingTableMenu currentMenu)
						|| currentMenu.containerId != containerId
						|| !currentMenu.stillValid(current)
						|| !currentMenu.hasBlankCanvas()
						|| !currentMenu.isOutputEmpty()) {
					return;
				}

				UUID draftId = UUID.randomUUID();
				saveDraftToDiskAsync(draftId, guidePng);

				var container = currentMenu.getTableContainer();
				container.removeItem(ua.smokedev1.endlesspaintings.menu.TracingTableMenu.SLOT_CANVAS, 1);

				if (writeToPalette) {
					net.minecraft.world.item.ItemStack palStack = container.getItem(ua.smokedev1.endlesspaintings.menu.TracingTableMenu.SLOT_PALETTE);
					if (palStack.is(ua.smokedev1.endlesspaintings.registry.ModItems.ARTIST_PALETTE) && palStack.getCount() == 1) {
						var cur = ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.getData(palStack);
						if (cur.isEmpty()) {
							ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.setData(palStack,
									new ua.smokedev1.endlesspaintings.data.PaletteData(
											ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.TRACING_PALETTE_KEY,
											template.palette()));
						}
					}
				}

				PaintingSize size = template.paintingSize();
				net.minecraft.world.item.ItemStack result = new net.minecraft.world.item.ItemStack(
						ua.smokedev1.endlesspaintings.registry.ModItems.UNFINISHED_PAINTING, 1);
				result.set(ua.smokedev1.endlesspaintings.registry.ModDataComponents.PAINTING_DATA,
						new PaintingData("", size.width(), size.height(),
								ua.smokedev1.endlesspaintings.data.FitMode.COVER,
								"", playerUuid, playerName,
								0.0F, 0.0F, 1.0F, 1.0F,
								ua.smokedev1.endlesspaintings.data.FrameStyle.FRAMELESS,
								java.time.Instant.now().getEpochSecond(), false,
								template.width(), template.height(), 0));
				result.set(ua.smokedev1.endlesspaintings.registry.ModDataComponents.DRAFT_ID, draftId);
				result.set(ua.smokedev1.endlesspaintings.registry.ModDataComponents.TRACING_TEMPLATE, template);

				container.setItem(ua.smokedev1.endlesspaintings.menu.TracingTableMenu.SLOT_OUTPUT, result);
				currentMenu.broadcastChanges();
				current.level().playSound(null, current.blockPosition(),
						net.minecraft.sounds.SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT,
						net.minecraft.sounds.SoundSource.PLAYERS, 0.9F, 1.05F);
			});
		});
		if (!queued) {
			player.displayClientMessage(Component.translatable("error.endless_paintings.server_busy").withStyle(ChatFormatting.RED), true);
		}
	}

	private static void handleUpdateGalleryPlaque(ua.smokedev1.endlesspaintings.network.payload.UpdateGalleryPlaquePayload payload, ServerPlayNetworking.Context context) {
		ServerPlayer player = context.player();
		if (player.isDeadOrDying() || !player.isAlive() || player.isSpectator()) return;
		if (!allowRateLimited(LAST_PLAQUE_MS, player.getUUID(), 300L)) return;
		BlockPos pos = payload.pos();
		var level = player.serverLevel();
		if (!level.isLoaded(pos)) return;
		if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0) return;
		if (level.getBlockEntity(pos) instanceof ua.smokedev1.endlesspaintings.block.GalleryPlaqueBlockEntity plaque) {
			if (!plaque.canEdit(player)) {
				player.displayClientMessage(Component.translatable("error.endless_paintings.no_permission").withStyle(ChatFormatting.RED), true);
				return;
			}
			plaque.setDescription(payload.description());
			level.playSound(null, pos, net.minecraft.sounds.SoundEvents.BOOK_PAGE_TURN,
					net.minecraft.sounds.SoundSource.BLOCKS, 0.7F, 1.1F);
		}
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
