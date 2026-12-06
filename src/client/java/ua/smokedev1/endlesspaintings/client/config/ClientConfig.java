package ua.smokedev1.endlesspaintings.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

public record ClientConfig(
		boolean downloadOnlinePaintings,
		long maxDiskCacheBytes,
		long maxTextureMemoryBytes,
		OrnamentOverlapMode ornamentOverlap
) {
	private static final Logger LOGGER = LoggerFactory.getLogger(EndlessPaintingsMod.MOD_ID + "/client-config");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	public ClientConfig {
		if (ornamentOverlap == null) {
			ornamentOverlap = OrnamentOverlapMode.FULL;
		}
	}

	public ClientConfig(boolean downloadOnlinePaintings, long maxDiskCacheBytes, long maxTextureMemoryBytes) {
		this(downloadOnlinePaintings, maxDiskCacheBytes, maxTextureMemoryBytes, OrnamentOverlapMode.FULL);
	}

	public enum OrnamentOverlapMode {
		FULL,
		BORDER_ONLY,
		OFF;

		public String translationKey() {
			return "config.endless_paintings.ornament_overlap." + name().toLowerCase(Locale.ROOT);
		}

		public OrnamentOverlapMode next() {
			OrnamentOverlapMode[] all = values();
			return all[(ordinal() + 1) % all.length];
		}

		public static OrnamentOverlapMode parseSafe(String raw) {
			if (raw == null || raw.isBlank()) return FULL;
			try {
				return valueOf(raw.trim().toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException e) {
				LOGGER.warn("Invalid client config ornamentOverlap '{}', falling back to FULL", raw);
				return FULL;
			}
		}
	}

	public ClientConfig withOrnamentOverlap(OrnamentOverlapMode mode) {
		return new ClientConfig(downloadOnlinePaintings, maxDiskCacheBytes, maxTextureMemoryBytes, mode != null ? mode : OrnamentOverlapMode.FULL);
	}

	public static ClientConfig defaults() {
		return new ClientConfig(
				true,
				268_435_456L, // 256 MiB
				67_108_864L,  // 64 MiB
				OrnamentOverlapMode.FULL
		);
	}

	public static ClientConfig loadOrCreate(Path path) {
		if (!Files.exists(path)) {
			ClientConfig def = defaults();
			save(path, def);
			return def;
		}
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			RawConfig raw = GSON.fromJson(reader, RawConfig.class);
			if (raw == null) {
				throw new JsonParseException("Client config file is empty");
			}
			ClientConfig def = defaults();
			boolean download = raw.downloadOnlinePaintings != null ? raw.downloadOnlinePaintings : def.downloadOnlinePaintings;
			long disk = clampLong("maxDiskCacheBytes", raw.maxDiskCacheBytes, def.maxDiskCacheBytes, 16_777_216L, 2_147_483_648L);
			long mem = clampLong("maxTextureMemoryBytes", raw.maxTextureMemoryBytes, def.maxTextureMemoryBytes, 16_777_216L, 536_870_912L);
			OrnamentOverlapMode overlap = OrnamentOverlapMode.parseSafe(raw.ornamentOverlap);
			return new ClientConfig(download, disk, mem, overlap);
		} catch (IOException | JsonParseException e) {
			LOGGER.error("Failed to read client config at {}: {}. Backing up and using defaults.", path, e.getMessage());
			try {
				Files.copy(path, path.resolveSibling(path.getFileName().toString() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException ex) {
				LOGGER.warn("Could not back up broken client config: {}", ex.getMessage());
			}
			ClientConfig def = defaults();
			save(path, def);
			return def;
		}
	}

	public static void save(Path path, ClientConfig config) {
		try {
			Path parent = path.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Path tmp = path.resolveSibling(path.getFileName().toString() + ".tmp");
			try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
				RawConfig r = new RawConfig();
				r.downloadOnlinePaintings = config.downloadOnlinePaintings;
				r.maxDiskCacheBytes = config.maxDiskCacheBytes;
				r.maxTextureMemoryBytes = config.maxTextureMemoryBytes;
				r.ornamentOverlap = config.ornamentOverlap.name();
				GSON.toJson(r, writer);
			}
			Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.error("Failed to save client config to {}: {}", path, e.getMessage());
		}
	}

	private static long clampLong(String key, Long val, long def, long min, long max) {
		if (val == null) {
			return def;
		}
		if (val < min || val > max) {
			long clamped = Math.max(min, Math.min(max, val));
			LOGGER.warn("Client config '{}' value {} out of range [{}..{}], clamped to {}", key, val, min, max, clamped);
			return clamped;
		}
		return val;
	}

	private static final class RawConfig {
		Boolean downloadOnlinePaintings;
		Long maxDiskCacheBytes;
		Long maxTextureMemoryBytes;
		String ornamentOverlap;
	}
}
