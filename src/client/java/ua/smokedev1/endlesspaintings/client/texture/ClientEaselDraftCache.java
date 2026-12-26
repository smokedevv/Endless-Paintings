package ua.smokedev1.endlesspaintings.client.texture;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaintingSize;
import ua.smokedev1.endlesspaintings.network.payload.EaselDraftSyncPayload;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Holds live WIP draft textures per (Dimension, Easel BlockPos) for authorized viewers only.
 * Enforces a bounded LRU cap (MAX_CACHED_DRAFTS) and always closes DynamicTexture/NativeImage
 * on eviction, update, revocation, and disconnect.
 */
public final class ClientEaselDraftCache {
	public record DraftEntry(ResourceLocation textureId, DynamicTexture texture, PaintingSize size, byte[] pngBytes, int width, int height) {
	}

	private record DraftKey(String dimensionId, BlockPos pos) {
	}

	private static final int MAX_CACHED_DRAFTS = 64;
	private static final long RESYNC_REQUEST_INTERVAL_MS = 10_000L;

	private final LinkedHashMap<DraftKey, DraftEntry> drafts = new LinkedHashMap<>(32, 0.75F, true);
	/** Finished-painting hashes of non-public easels, received only when this player may see them. */
	private final Map<DraftKey, String> artworkHashes = new HashMap<>();
	private final Map<DraftKey, Long> lastRequestMs = new HashMap<>();

	private static String currentDimensionId() {
		Minecraft mc = Minecraft.getInstance();
		if (mc != null && mc.level != null) {
			ResourceKey<Level> dim = mc.level.dimension();
			if (dim != null) {
				return dim.location().getPath().replaceAll("[^a-z0-9_.-]", "_");
			}
		}
		return "overworld";
	}

	private static DraftKey keyOf(BlockPos pos) {
		return new DraftKey(currentDimensionId(), pos.immutable());
	}

	public synchronized void onSyncOnRenderThread(EaselDraftSyncPayload payload) {
		DraftKey key = keyOf(payload.easelPos());
		removeOnRenderThread(key);
		String hash = payload.artworkHash();
		if (hash != null && ua.smokedev1.endlesspaintings.data.PaintingData.isValidHash(hash)) {
			if (artworkHashes.size() > 512) artworkHashes.clear();
			artworkHashes.put(key, hash);
		} else {
			artworkHashes.remove(key);
		}

		byte[] bytes = payload.draftPngBytes();
		if (bytes == null || bytes.length == 0) {
			return;
		}
		try {
			if (!PngHeader.fitsWithin(bytes, 128)) { // drafts are at most 128x128
				throw new java.io.IOException("not a PNG or larger than 128x128");
			}
			NativeImage img = NativeImage.read(new ByteArrayInputStream(bytes));
			DynamicTexture dyn = new DynamicTexture(img);
			BlockPos pos = key.pos();
			ResourceLocation loc = EndlessPaintingsMod.id(
					"dynamic/easel_draft_" + key.dimensionId() + "_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ());
			Minecraft.getInstance().getTextureManager().register(loc, dyn);
			PaintingSize size = PaintingSize.byIndexSafe(payload.sizeIndex());
			drafts.put(key, new DraftEntry(loc, dyn, size, bytes, img.getWidth(), img.getHeight()));
			evictOverCapOnRenderThread();
		} catch (Exception e) {
			EndlessPaintingsMod.LOGGER.warn("Failed to decode easel draft at {}: {}", key.pos(), e.getMessage());
		}
	}

	public synchronized @Nullable DraftEntry get(BlockPos pos) {
		return drafts.get(keyOf(pos));
	}

	public synchronized @Nullable String getArtworkHash(BlockPos pos) {
		return artworkHashes.get(keyOf(pos));
	}

	/**
	 * Returns true if the caller should ask the server for this easel's data now: at most once per
	 * {@value #RESYNC_REQUEST_INTERVAL_MS} ms per easel.
	 */
	public synchronized boolean shouldRequest(BlockPos pos) {
		long now = System.currentTimeMillis();
		DraftKey key = keyOf(pos);
		Long last = lastRequestMs.get(key);
		if (last != null && now - last < RESYNC_REQUEST_INTERVAL_MS) return false;
		if (lastRequestMs.size() > 4096) lastRequestMs.clear();
		lastRequestMs.put(key, now);
		return true;
	}

	public synchronized void clearAllOnRenderThread() {
		Minecraft mc = Minecraft.getInstance();
		TextureManager tm = mc != null ? mc.getTextureManager() : null;
		for (DraftEntry entry : drafts.values()) {
			release(tm, entry);
		}
		drafts.clear();
		artworkHashes.clear();
		lastRequestMs.clear();
	}

	private void evictOverCapOnRenderThread() {
		if (drafts.size() <= MAX_CACHED_DRAFTS) return;
		Minecraft mc = Minecraft.getInstance();
		TextureManager tm = mc != null ? mc.getTextureManager() : null;
		Iterator<Map.Entry<DraftKey, DraftEntry>> it = drafts.entrySet().iterator();
		while (drafts.size() > MAX_CACHED_DRAFTS && it.hasNext()) {
			Map.Entry<DraftKey, DraftEntry> eldest = it.next();
			it.remove();
			release(tm, eldest.getValue());
		}
	}

	private void removeOnRenderThread(DraftKey key) {
		DraftEntry old = drafts.remove(key);
		if (old != null) {
			Minecraft mc = Minecraft.getInstance();
			release(mc != null ? mc.getTextureManager() : null, old);
		}
	}

	private static void release(@Nullable TextureManager tm, DraftEntry entry) {
		try {
			if (tm != null) tm.release(entry.textureId());
		} catch (Throwable ignored) {
		}
		try {
			entry.texture().close();
		} catch (Throwable ignored) {
		}
	}
}
