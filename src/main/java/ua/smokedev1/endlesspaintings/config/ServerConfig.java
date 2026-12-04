package ua.smokedev1.endlesspaintings.config;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public record ServerConfig(
		boolean allowlistEnabled,
		List<String> allowedDomains,
		List<String> blockedDomains,
		int maxDownloadBytes,
		int maxInputWidth,
		int maxInputHeight,
		long maxInputPixels,
		int maxOutputSide,
		long diskQuotaBytes,
		int playerCooldownSeconds,
		CreatePermission createPermission,
		int adminPermissionLevel,
		int connectTimeoutMs,
		int readTimeoutMs,
		int totalTimeoutMs,
		int maxConcurrentDownloads,
		int maxQueuedDownloads
) {
	private static final Logger LOGGER = LoggerFactory.getLogger(EndlessPaintingsMod.MOD_ID + "/config");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	public enum CreatePermission {
		ALL,
		OPERATORS,
		CREATIVE_ONLY
	}

	public static ServerConfig defaults() {
		return new ServerConfig(
				false,
				List.of(),
				List.of(),
				5_242_880,       // 5 MiB
				4096,
				4096,
				16_777_216L,     // 16 MP
				1024,
				536_870_912L,    // 512 MiB
				5,
				CreatePermission.ALL,
				2,
				5_000,
				10_000,
				15_000,
				4,
				16
		);
	}

	public static ServerConfig loadOrCreate(Path path) {
		if (!Files.exists(path)) {
			ServerConfig def = defaults();
			save(path, def);
			return def;
		}
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			RawConfig raw = GSON.fromJson(reader, RawConfig.class);
			if (raw == null) {
				throw new JsonParseException("Config file is empty");
			}
			ServerConfig validated = validate(raw);
			return validated;
		} catch (IOException | JsonParseException e) {
			LOGGER.error("Failed to read server config at {}: {}. Backing up broken file and using safe defaults.", path, e.getMessage());
			backupBroken(path);
			ServerConfig def = defaults();
			save(path, def);
			return def;
		}
	}

	public static ServerConfig loadStrict(Path path) throws IOException, JsonParseException {
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			RawConfig raw = GSON.fromJson(reader, RawConfig.class);
			if (raw == null) {
				throw new JsonParseException("Config file is empty");
			}
			return validate(raw);
		}
	}

	public static void save(Path path, ServerConfig config) {
		try {
			Path parent = path.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Path tmp = path.resolveSibling(path.getFileName().toString() + ".tmp");
			try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
				GSON.toJson(RawConfig.from(config), writer);
			}
			Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.error("Failed to save server config to {}: {}", path, e.getMessage());
		}
	}

	private static void backupBroken(Path path) {
		try {
			Path backup = path.resolveSibling(path.getFileName().toString() + ".broken");
			Files.copy(path, backup, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.warn("Could not create backup of broken config {}: {}", path, e.getMessage());
		}
	}

	private static ServerConfig validate(RawConfig raw) {
		ServerConfig def = defaults();
		boolean allowlistEnabled = raw.allowlistEnabled != null ? raw.allowlistEnabled : def.allowlistEnabled;
		List<String> allowedDomains = sanitizeDomains("allowedDomains", raw.allowedDomains);
		List<String> blockedDomains = sanitizeDomains("blockedDomains", raw.blockedDomains);

		int maxDownloadBytes = clampInt("maxDownloadBytes", raw.maxDownloadBytes, def.maxDownloadBytes, 65_536, 26_214_400);
		int maxInputWidth = clampInt("maxInputWidth", raw.maxInputWidth, def.maxInputWidth, 128, 8192);
		int maxInputHeight = clampInt("maxInputHeight", raw.maxInputHeight, def.maxInputHeight, 128, 8192);
		long maxInputPixels = clampLong("maxInputPixels", raw.maxInputPixels, def.maxInputPixels, 16_384L, 33_554_432L);
		int maxOutputSide = clampInt("maxOutputSide", raw.maxOutputSide, def.maxOutputSide, 128, 2048);
		long diskQuotaBytes = clampLong("diskQuotaBytes", raw.diskQuotaBytes, def.diskQuotaBytes, 10_485_760L, 10_737_418_240L);
		int playerCooldownSeconds = clampInt("playerCooldownSeconds", raw.playerCooldownSeconds, def.playerCooldownSeconds, 0, 3600);
		CreatePermission createPermission = parsePermission(raw.createPermission, def.createPermission);
		int adminPermissionLevel = clampInt("adminPermissionLevel", raw.adminPermissionLevel, def.adminPermissionLevel, 1, 4);
		int connectTimeoutMs = clampInt("connectTimeoutMs", raw.connectTimeoutMs, def.connectTimeoutMs, 1_000, 30_000);
		int readTimeoutMs = clampInt("readTimeoutMs", raw.readTimeoutMs, def.readTimeoutMs, 1_000, 30_000);
		int totalTimeoutMs = clampInt("totalTimeoutMs", raw.totalTimeoutMs, def.totalTimeoutMs, 2_000, 60_000);
		int maxConcurrentDownloads = clampInt("maxConcurrentDownloads", raw.maxConcurrentDownloads, def.maxConcurrentDownloads, 1, 16);
		int maxQueuedDownloads = clampInt("maxQueuedDownloads", raw.maxQueuedDownloads, def.maxQueuedDownloads, 1, 64);

		return new ServerConfig(
				allowlistEnabled,
				allowedDomains,
				blockedDomains,
				maxDownloadBytes,
				maxInputWidth,
				maxInputHeight,
				maxInputPixels,
				maxOutputSide,
				diskQuotaBytes,
				playerCooldownSeconds,
				createPermission,
				adminPermissionLevel,
				connectTimeoutMs,
				readTimeoutMs,
				totalTimeoutMs,
				maxConcurrentDownloads,
				maxQueuedDownloads
		);
	}

	private static List<String> sanitizeDomains(String field, List<String> input) {
		if (input == null) {
			return List.of();
		}
		List<String> out = new ArrayList<>();
		for (String entry : input) {
			if (entry == null) {
				continue;
			}
			String trimmed = entry.trim().toLowerCase(Locale.ROOT);
			if (trimmed.isEmpty() || trimmed.length() > 253 || trimmed.contains("/") || trimmed.contains(" ")) {
				LOGGER.warn("Ignoring invalid domain entry '{}' in {}", entry, field);
				continue;
			}
			out.add(trimmed);
		}
		return List.copyOf(out);
	}

	private static CreatePermission parsePermission(String value, CreatePermission def) {
		if (value == null) {
			return def;
		}
		try {
			return CreatePermission.valueOf(value.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			LOGGER.warn("Invalid createPermission '{}', falling back to {}", value, def);
			return def;
		}
	}

	private static int clampInt(String key, Integer val, int def, int min, int max) {
		if (val == null) {
			return def;
		}
		if (val < min || val > max) {
			int clamped = Math.max(min, Math.min(max, val));
			LOGGER.warn("Server config '{}' value {} out of range [{}..{}], clamped to {}", key, val, min, max, clamped);
			return clamped;
		}
		return val;
	}

	private static long clampLong(String key, Long val, long def, long min, long max) {
		if (val == null) {
			return def;
		}
		if (val < min || val > max) {
			long clamped = Math.max(min, Math.min(max, val));
			LOGGER.warn("Server config '{}' value {} out of range [{}..{}], clamped to {}", key, val, min, max, clamped);
			return clamped;
		}
		return val;
	}

	private static final class RawConfig {
		Boolean allowlistEnabled;
		List<String> allowedDomains;
		List<String> blockedDomains;
		Integer maxDownloadBytes;
		Integer maxInputWidth;
		Integer maxInputHeight;
		Long maxInputPixels;
		Integer maxOutputSide;
		Long diskQuotaBytes;
		Integer playerCooldownSeconds;
		String createPermission;
		Integer adminPermissionLevel;
		Integer connectTimeoutMs;
		Integer readTimeoutMs;
		Integer totalTimeoutMs;
		Integer maxConcurrentDownloads;
		Integer maxQueuedDownloads;

		static RawConfig from(ServerConfig c) {
			RawConfig r = new RawConfig();
			r.allowlistEnabled = c.allowlistEnabled;
			r.allowedDomains = new ArrayList<>(c.allowedDomains);
			r.blockedDomains = new ArrayList<>(c.blockedDomains);
			r.maxDownloadBytes = c.maxDownloadBytes;
			r.maxInputWidth = c.maxInputWidth;
			r.maxInputHeight = c.maxInputHeight;
			r.maxInputPixels = c.maxInputPixels;
			r.maxOutputSide = c.maxOutputSide;
			r.diskQuotaBytes = c.diskQuotaBytes;
			r.playerCooldownSeconds = c.playerCooldownSeconds;
			r.createPermission = c.createPermission.name();
			r.adminPermissionLevel = c.adminPermissionLevel;
			r.connectTimeoutMs = c.connectTimeoutMs;
			r.readTimeoutMs = c.readTimeoutMs;
			r.totalTimeoutMs = c.totalTimeoutMs;
			r.maxConcurrentDownloads = c.maxConcurrentDownloads;
			r.maxQueuedDownloads = c.maxQueuedDownloads;
			return r;
		}
	}
}
