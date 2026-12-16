package ua.smokedev1.endlesspaintings.client.texture;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaintingSize;
import ua.smokedev1.endlesspaintings.network.payload.EaselDraftSyncPayload;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Holds live WIP draft textures per Easel BlockPos for authorized viewers only.
 * Always closes DynamicTexture/NativeImage on update, revocation, and disconnect.
 */
public final class ClientEaselDraftCache {
	public record DraftEntry(ResourceLocation textureId, DynamicTexture texture, PaintingSize size, byte[] pngBytes, int width, int height) {
	}

	private static final long RESYNC_REQUEST_INTERVAL_MS = 10_000L;

	private final Map<BlockPos, DraftEntry> drafts = new HashMap<>();
	/** Finished-painting hashes of non-public easels, received only when this player may see them. */
	private final Map<BlockPos, String> artworkHashes = new HashMap<>();
	private final Map<BlockPos, Long> lastRequestMs = new HashMap<>();

	public synchronized void onSyncOnRenderThread(EaselDraftSyncPayload payload) {
		BlockPos pos = payload.easelPos().immutable();
		removeOnRenderThread(pos);
		String hash = payload.artworkHash();
		if (hash != null && ua.smokedev1.endlesspaintings.data.PaintingData.isValidHash(hash)) {
			artworkHashes.put(pos, hash);
		} else {
			artworkHashes.remove(pos);
		}

		byte[] bytes = payload.draftPngBytes();
		if (bytes == null || bytes.length == 0) {
			return;
		}
		try {
			NativeImage img = NativeImage.read(new ByteArrayInputStream(bytes));
			DynamicTexture dyn = new DynamicTexture(img);
			ResourceLocation loc = EndlessPaintingsMod.id("dynamic/easel_draft_" + pos.getX() + "_" + pos.getY() + "_" + pos.getZ());
			Minecraft.getInstance().getTextureManager().register(loc, dyn);
			PaintingSize size = PaintingSize.byIndexSafe(payload.sizeIndex());
			drafts.put(pos, new DraftEntry(loc, dyn, size, bytes, img.getWidth(), img.getHeight()));
		} catch (Exception e) {
			EndlessPaintingsMod.LOGGER.warn("Failed to decode easel draft at {}: {}", pos, e.getMessage());
		}
	}

	public synchronized @Nullable DraftEntry get(BlockPos pos) {
		return drafts.get(pos);
	}

	public synchronized @Nullable String getArtworkHash(BlockPos pos) {
		return artworkHashes.get(pos);
	}

	/**
	 * Returns true if the caller should ask the server for this easel's data now: at most once per
	 * {@value #RESYNC_REQUEST_INTERVAL_MS} ms per easel.
	 */
	public synchronized boolean shouldRequest(BlockPos pos) {
		long now = System.currentTimeMillis();
		Long last = lastRequestMs.get(pos);
		if (last != null && now - last < RESYNC_REQUEST_INTERVAL_MS) return false;
		if (lastRequestMs.size() > 4096) lastRequestMs.clear();
		lastRequestMs.put(pos.immutable(), now);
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

	private void removeOnRenderThread(BlockPos pos) {
		DraftEntry old = drafts.remove(pos);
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
