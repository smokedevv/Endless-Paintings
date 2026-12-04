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

public record ClientConfig(
		boolean downloadOnlinePaintings,
		long maxDiskCacheBytes,
		long maxTextureMemoryBytes
) {
	private static final Logger LOGGER = LoggerFactory.getLogger(EndlessPaintingsMod.MOD_ID + "/client-config");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	public static ClientConfig defaults() {
		return new ClientConfig(
				true,
				268_435_456L, // 256 MiB
				67_108_864L   // 64 MiB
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
			return new ClientConfig(download, disk, mem);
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
	}
}
