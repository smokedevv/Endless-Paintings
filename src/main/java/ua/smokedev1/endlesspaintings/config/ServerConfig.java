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
import java.util.Locale;

public record ServerConfig(
		long diskQuotaBytes,
		CreatePermission createPermission,
		int adminPermissionLevel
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
				536_870_912L, // 512 MiB
				CreatePermission.ALL,
				2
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
			return validate(raw);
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
		long diskQuotaBytes = clampLong("diskQuotaBytes", raw.diskQuotaBytes, def.diskQuotaBytes, 10_485_760L, 10_737_418_240L);
		CreatePermission createPermission = parsePermission(raw.createPermission, def.createPermission);
		int adminPermissionLevel = clampInt("adminPermissionLevel", raw.adminPermissionLevel, def.adminPermissionLevel, 1, 4);
		return new ServerConfig(diskQuotaBytes, createPermission, adminPermissionLevel);
	}

	private static CreatePermission parsePermission(String value, CreatePermission def) {
		if (value == null) return def;
		try {
			return CreatePermission.valueOf(value.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			LOGGER.warn("Invalid createPermission '{}', falling back to {}", value, def);
			return def;
		}
	}

	private static int clampInt(String key, Integer val, int def, int min, int max) {
		if (val == null) return def;
		if (val < min || val > max) {
			int clamped = Math.max(min, Math.min(max, val));
			LOGGER.warn("Server config '{}' value {} out of range [{}..{}], clamped to {}", key, val, min, max, clamped);
			return clamped;
		}
		return val;
	}

	private static long clampLong(String key, Long val, long def, long min, long max) {
		if (val == null) return def;
		if (val < min || val > max) {
			long clamped = Math.max(min, Math.min(max, val));
			LOGGER.warn("Server config '{}' value {} out of range [{}..{}], clamped to {}", key, val, min, max, clamped);
			return clamped;
		}
		return val;
	}

	private static final class RawConfig {
		Long diskQuotaBytes;
		String createPermission;
		Integer adminPermissionLevel;

		static RawConfig from(ServerConfig c) {
			RawConfig r = new RawConfig();
			r.diskQuotaBytes = c.diskQuotaBytes;
			r.createPermission = c.createPermission.name();
			r.adminPermissionLevel = c.adminPermissionLevel;
			return r;
		}
	}
}
