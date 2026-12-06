package ua.smokedev1.endlesspaintings.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.FrameStyle;

import java.util.EnumMap;
import java.util.Map;

/**
 * Tracks availability of standalone 128x128 frame style texture sheets.
 * If a style's texture is missing or fails to load, logs a single WARN and returns null so the renderer
 * degrades gracefully to a solid thin border line in style.fallbackRgb() without crashing or showing purple checkerboard.
 */
public final class FrameTextureRegistry {
	private static final Map<FrameStyle, Boolean> AVAILABLE = new EnumMap<>(FrameStyle.class);
	private static volatile boolean initialized = false;

	private FrameTextureRegistry() {
	}

	public static synchronized void reload(ResourceManager resourceManager) {
		AVAILABLE.clear();
		for (FrameStyle style : FrameStyle.values()) {
			ResourceLocation loc = style.sheetTexture();
			if (loc == null) {
				AVAILABLE.put(style, false);
				continue;
			}
			boolean present = resourceManager != null && resourceManager.getResource(loc).isPresent();
			AVAILABLE.put(style, present);
			if (!present) {
				EndlessPaintingsMod.LOGGER.warn("Frame style '{}' texture '{}' missing; degrading to thin border line.", style.getSerializedName(), loc);
			}
		}
		initialized = true;
	}

	public static void invalidate() {
		initialized = false;
	}

	public static @Nullable ResourceLocation resolveSheetOrNull(FrameStyle style) {
		return resolveSheetOrNull(style, 0);
	}

	public static @Nullable ResourceLocation resolveSheetOrNull(FrameStyle style, int animFrame) {
		if (style == null || style.isFrameless()) {
			return null;
		}
		if (!initialized) {
			Minecraft mc = Minecraft.getInstance();
			if (mc != null && mc.getResourceManager() != null) {
				reload(mc.getResourceManager());
			}
		}
		return Boolean.TRUE.equals(AVAILABLE.get(style)) ? style.sheetTexture(animFrame) : null;
	}
}
