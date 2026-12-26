package ua.smokedev1.endlesspaintings.client.texture;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.client.EndlessPaintingsClient;
import ua.smokedev1.endlesspaintings.client.config.ClientConfig;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder;
import ua.smokedev1.endlesspaintings.network.payload.ImageChunkAckPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageChunkPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageMissingPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageStatusUpdatePayload;
import ua.smokedev1.endlesspaintings.network.payload.RequestImagePayload;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Coordinates visibility-gated painting image requests, disk caching, chunk reassembly,
 * off-thread NativeImage decoding, GPU LRU cache, privacy toggle, and negative caching (T-16b).
 */
public final class ClientImageManager {
	public static final ResourceLocation PLACEHOLDER_LOADING = EndlessPaintingsMod.id("textures/entity/placeholder_loading.png");
	public static final ResourceLocation PLACEHOLDER_MISSING = EndlessPaintingsMod.id("textures/entity/placeholder_missing.png");
	public static final ResourceLocation PLACEHOLDER_BANNED = EndlessPaintingsMod.id("textures/entity/placeholder_banned.png");
	public static final ResourceLocation PLACEHOLDER_DISABLED = EndlessPaintingsMod.id("textures/entity/placeholder_disabled.png");

	private static final long RATE_LIMIT_BACKOFF_MS = 5_000L;

	public enum State {
		READY,
		LOADING,
		MISSING,
		BANNED,
		DISABLED
	}

	public record ResolvedTexture(ResourceLocation location, int width, int height, State state) {
	}

	private final ChunkReassembler reassembler = new ChunkReassembler();
	private final Map<String, State> negativeCache = new ConcurrentHashMap<>();
	private final Map<String, Long> retryAfterMs = new ConcurrentHashMap<>();
	private final Set<String> requestedHashes = ConcurrentHashMap.newKeySet();

	private final ExecutorService workerPool = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "endless-paintings-client-decode");
		t.setDaemon(true);
		return t;
	});

	private volatile ClientDiskCache diskCache;
	private volatile ClientTextureCache textureCache;
	private int tickCounter = 0;

	public void onJoinServer(String serverKey) {
		ClientTextureCache oldTc = this.textureCache;
		if (oldTc != null) {
			Minecraft mc = Minecraft.getInstance();
			if (mc != null && !mc.isSameThread()) {
				mc.execute(oldTc::clearAllOnRenderThread);
			} else {
				oldTc.clearAllOnRenderThread();
			}
		}
		reassembler.clear();
		negativeCache.clear();
		retryAfterMs.clear();
		requestedHashes.clear();

		ClientConfig cfg = EndlessPaintingsClient.getClientConfig();
		String serverId = ImageValidatorAndEncoder.sha256Hex(serverKey.getBytes(StandardCharsets.UTF_8)).substring(0, 16);
		Path gameDir = Minecraft.getInstance().gameDirectory.toPath();
		Path cacheDir = gameDir.resolve("endless_paintings_cache").resolve(serverId);
		this.diskCache = new ClientDiskCache(cacheDir, cfg.maxDiskCacheBytes());
		ClientTextureCache nextTc = new ClientTextureCache(cfg.maxTextureMemoryBytes());
		nextTc.setEvictionListener(requestedHashes::remove);
		this.textureCache = nextTc;
	}

	public void onDisconnectOnRenderThread() {
		reassembler.clear();
		negativeCache.clear();
		retryAfterMs.clear();
		requestedHashes.clear();
		ClientTextureCache tc = this.textureCache;
		if (tc != null) {
			tc.clearAllOnRenderThread();
		}
		this.textureCache = null;
		this.diskCache = null;
	}

	public void onClientTickOnRenderThread() {
		ClientTextureCache tc = this.textureCache;
		if (tc != null) {
			tc.flushPendingUploadsOnRenderThread();
		}
		if (++tickCounter >= 100) { // every 5s
			tickCounter = 0;
			for (String timedOut : reassembler.evictTimedOut()) {
				requestedHashes.remove(timedOut);
				retryAfterMs.put(timedOut, System.currentTimeMillis() + RATE_LIMIT_BACKOFF_MS);
			}
		}
	}

	/**
	 * Called from CustomPaintingRenderer ONLY for paintings currently being rendered (visibility-gated).
	 */
	public ResolvedTexture resolveForRender(String hash) {
		if (!PaintingData.isValidHash(hash)) {
			return new ResolvedTexture(PLACEHOLDER_MISSING, 32, 32, State.MISSING);
		}
		if (!EndlessPaintingsClient.getClientConfig().downloadOnlinePaintings()) {
			return new ResolvedTexture(PLACEHOLDER_DISABLED, 32, 32, State.DISABLED);
		}
		State neg = negativeCache.get(hash);
		if (neg == State.BANNED) {
			return new ResolvedTexture(PLACEHOLDER_BANNED, 32, 32, State.BANNED);
		}
		if (neg == State.MISSING) {
			return new ResolvedTexture(PLACEHOLDER_MISSING, 32, 32, State.MISSING);
		}

		ClientTextureCache tc = this.textureCache;
		if (tc == null) {
			return new ResolvedTexture(PLACEHOLDER_LOADING, 32, 32, State.LOADING);
		}

		ClientTextureCache.TextureEntry cached = tc.get(hash);
		if (cached != null) {
			return new ResolvedTexture(cached.location(), cached.width(), cached.height(), State.READY);
		}

		Long backoffUntil = retryAfterMs.get(hash);
		if (backoffUntil != null && System.currentTimeMillis() < backoffUntil) {
			return new ResolvedTexture(PLACEHOLDER_LOADING, 32, 32, State.LOADING);
		}

		// Trigger async load (disk cache first, otherwise C2S RequestImage) once per hash
		if (requestedHashes.add(hash)) {
			triggerLoad(hash);
		}
		return new ResolvedTexture(PLACEHOLDER_LOADING, 32, 32, State.LOADING);
	}

	private void triggerLoad(String hash) {
		ClientDiskCache dc = this.diskCache;
		workerPool.execute(() -> {
			if (dc != null) {
				Optional<byte[]> fromDisk = dc.get(hash);
				if (fromDisk.isPresent()) {
					byte[] bytes = fromDisk.get();
					if (ImageValidatorAndEncoder.sha256Hex(bytes).equals(hash)) {
						decodeAndEnqueue(hash, bytes);
						return;
					} else {
						dc.delete(hash);
					}
				}
			}
			// Not in disk cache -> request from server on render thread
			Minecraft.getInstance().execute(() -> {
				if (ClientPlayNetworking.canSend(RequestImagePayload.TYPE)) {
					ClientPlayNetworking.send(new RequestImagePayload(hash));
				} else {
					requestedHashes.remove(hash);
				}
			});
		});
	}

	public void onImageChunk(ImageChunkPayload payload) {
		String hash = payload.hash();
		Optional<byte[]> completed = reassembler.onChunk(payload, (h, ackedIdx) -> {
			if (ClientPlayNetworking.canSend(ImageChunkAckPayload.TYPE)) {
				ClientPlayNetworking.send(new ImageChunkAckPayload(h, ackedIdx));
			}
		});
		if (completed.isPresent()) {
			byte[] pngBytes = completed.get();
			ClientDiskCache dc = this.diskCache;
			workerPool.execute(() -> {
				if (dc != null) {
					dc.put(hash, pngBytes);
				}
				decodeAndEnqueue(hash, pngBytes);
			});
		} else if (!reassembler.isInFlight(hash)) {
			// Dropped due to corrupt chunk / SHA-256 mismatch -> allow retry after backoff
			requestedHashes.remove(hash);
			retryAfterMs.put(hash, System.currentTimeMillis() + RATE_LIMIT_BACKOFF_MS);
		}
	}

	public void onImageMissing(ImageMissingPayload payload) {
		String hash = payload.hash();
		requestedHashes.remove(hash);
		reassembler.cancel(hash);
		if (payload.reason() == ImageMissingPayload.REASON_BANNED) {
			negativeCache.put(hash, State.BANNED);
			ClientDiskCache dc = this.diskCache;
			if (dc != null) workerPool.execute(() -> dc.delete(hash));
			ClientTextureCache tc = this.textureCache;
			if (tc != null) tc.evict(hash);
		} else if (payload.reason() == ImageMissingPayload.REASON_NOT_FOUND) {
			negativeCache.put(hash, State.MISSING);
		} else if (payload.reason() == ImageMissingPayload.REASON_RATE_LIMITED) {
			retryAfterMs.put(hash, System.currentTimeMillis() + RATE_LIMIT_BACKOFF_MS);
		}
	}

	public void onImageStatusUpdate(ImageStatusUpdatePayload payload) {
		String hash = payload.hash();
		if (payload.status() == ImageStatusUpdatePayload.STATUS_BANNED) {
			negativeCache.put(hash, State.BANNED);
			requestedHashes.remove(hash);
			reassembler.cancel(hash);
			ClientTextureCache tc = this.textureCache;
			if (tc != null) tc.evict(hash);
			ClientDiskCache dc = this.diskCache;
			if (dc != null) workerPool.execute(() -> dc.delete(hash));
		} else if (payload.status() == ImageStatusUpdatePayload.STATUS_AVAILABLE) {
			negativeCache.remove(hash);
			retryAfterMs.remove(hash);
			requestedHashes.remove(hash);
		}
	}

	private void decodeAndEnqueue(String hash, byte[] pngBytes) {
		if (negativeCache.containsKey(hash)) {
			requestedHashes.remove(hash);
			return;
		}
		ClientTextureCache tc = this.textureCache;
		if (tc == null) {
			requestedHashes.remove(hash);
			return;
		}
		try {
			// Server images are at most 128x128; never decode something huge a server (or a corrupt cache) sends
			if (!PngHeader.fitsWithin(pngBytes, 1024)) {
				throw new java.io.IOException("not a PNG or larger than 1024x1024");
			}
			NativeImage img = NativeImage.read(new ByteArrayInputStream(pngBytes));
			if (negativeCache.containsKey(hash)) {
				img.close();
				requestedHashes.remove(hash);
				return;
			}
			tc.enqueueDecodedImage(hash, img);
		} catch (Exception e) {
			EndlessPaintingsMod.LOGGER.warn("Failed to decode client painting {}: {}", hash, e.getMessage());
			negativeCache.put(hash, State.MISSING);
			requestedHashes.remove(hash);
		}
	}
}
