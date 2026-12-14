package ua.smokedev1.endlesspaintings.client.texture;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Memory-budgeted LRU GPU texture cache (T-17).
 * Guarantees NativeImage.close() / DynamicTexture.close() and TextureManager.release()
 * on eviction, ban, and disconnect. Uploads at most MAX_UPLOADS_PER_FRAME per render tick.
 */
public final class ClientTextureCache {
	public static final int MAX_UPLOADS_PER_FRAME = 2;

	public record TextureEntry(ResourceLocation location, DynamicTexture texture, int width, int height, long estimatedBytes) {
	}

	private record PendingUpload(String hash, NativeImage nativeImage) {
	}

	private final long maxMemoryBytes;
	private final LinkedHashMap<String, TextureEntry> lru = new LinkedHashMap<>(64, 0.75F, true);
	private final Queue<PendingUpload> pendingUploads = new ConcurrentLinkedQueue<>();
	private long currentMemoryBytes = 0L;
	private boolean closed = false;
	private java.util.function.Consumer<String> onEvict = hash -> {};

	public ClientTextureCache(long maxMemoryBytes) {
		this.maxMemoryBytes = Math.max(16_777_216L, maxMemoryBytes);
	}

	public synchronized void setEvictionListener(java.util.function.Consumer<String> listener) {
		this.onEvict = listener != null ? listener : hash -> {};
	}

	/**
	 * Called from worker thread after decoding PNG bytes into NativeImage off the render thread.
	 */
	public synchronized void enqueueDecodedImage(String hash, NativeImage image) {
		if (image == null) return;
		if (closed) {
			try {
				image.close();
			} catch (Throwable ignored) {
			}
			return;
		}
		pendingUploads.add(new PendingUpload(hash, image));
	}

	/**
	 * Must be called on the Render Thread (e.g. ClientTickEvents.END_CLIENT_TICK).
	 * Uploads at most MAX_UPLOADS_PER_FRAME textures to avoid frame hitching.
	 */
	public void flushPendingUploadsOnRenderThread() {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.getTextureManager() == null) {
			return;
		}
		TextureManager tm = mc.getTextureManager();
		int uploaded = 0;
		while (uploaded < MAX_UPLOADS_PER_FRAME) {
			PendingUpload next = pendingUploads.poll();
			if (next == null) {
				break;
			}
			registerOnRenderThread(tm, next.hash(), next.nativeImage());
			uploaded++;
		}
	}

	private synchronized void registerOnRenderThread(TextureManager tm, String hash, NativeImage img) {
		if (closed) {
			try {
				img.close();
			} catch (Throwable ignored) {
			}
			return;
		}
		int w = img.getWidth();
		int h = img.getHeight();
		long bytes = (long) w * (long) h * 4L;

		TextureEntry existing = lru.remove(hash);
		if (existing != null) {
			currentMemoryBytes -= existing.estimatedBytes();
			releaseEntry(tm, existing);
		}

		ResourceLocation loc = EndlessPaintingsMod.id("dynamic/painting_" + hash);
		DynamicTexture dyn = new DynamicTexture(img);
		tm.register(loc, dyn);

		lru.put(hash, new TextureEntry(loc, dyn, w, h, bytes));
		currentMemoryBytes += bytes;
		evictIfOverBudget(tm);
	}

	public synchronized TextureEntry get(String hash) {
		return lru.get(hash);
	}

	public synchronized void evict(String hash) {
		// Also purge any pending not-yet-uploaded NativeImages for this hash (e.g. banned mid-decode)
		Iterator<PendingUpload> pit = pendingUploads.iterator();
		while (pit.hasNext()) {
			PendingUpload p = pit.next();
			if (p.hash().equals(hash)) {
				pit.remove();
				try {
					p.nativeImage().close();
				} catch (Throwable ignored) {
				}
			}
		}
		Minecraft mc = Minecraft.getInstance();
		TextureManager tm = mc != null ? mc.getTextureManager() : null;
		TextureEntry entry = lru.remove(hash);
		if (entry != null) {
			currentMemoryBytes -= entry.estimatedBytes();
			releaseEntry(tm, entry);
		}
	}

	public synchronized void clearAllOnRenderThread() {
		closed = true;
		// Close any queued NativeImages that were never uploaded
		PendingUpload pending;
		while ((pending = pendingUploads.poll()) != null) {
			try {
				pending.nativeImage().close();
			} catch (Throwable ignored) {
			}
		}

		Minecraft mc = Minecraft.getInstance();
		TextureManager tm = mc != null ? mc.getTextureManager() : null;
		for (TextureEntry entry : lru.values()) {
			releaseEntry(tm, entry);
		}
		lru.clear();
		currentMemoryBytes = 0L;
	}

	public synchronized long getCurrentMemoryBytes() {
		return currentMemoryBytes;
	}

	public synchronized int getLoadedCount() {
		return lru.size();
	}

	private void evictIfOverBudget(TextureManager tm) {
		Iterator<Map.Entry<String, TextureEntry>> it = lru.entrySet().iterator();
		while (currentMemoryBytes > maxMemoryBytes && it.hasNext()) {
			Map.Entry<String, TextureEntry> e = it.next();
			String evictedHash = e.getKey();
			TextureEntry oldest = e.getValue();
			it.remove();
			currentMemoryBytes -= oldest.estimatedBytes();
			releaseEntry(tm, oldest);
			onEvict.accept(evictedHash);
		}
	}

	private static void releaseEntry(TextureManager tm, TextureEntry entry) {
		try {
			if (tm != null) {
				tm.release(entry.location());
			}
		} catch (Throwable ignored) {
		}
		try {
			entry.texture().close();
		} catch (Throwable ignored) {
		}
	}
}
