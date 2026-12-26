package ua.smokedev1.endlesspaintings.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.FrameStyle;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public record ServerConfig(
		long diskQuotaBytes,
		CreatePermission createPermission,
		int adminPermissionLevel,
		List<String> allowedFrameStyles,
		boolean refundPaintOnUndo,
		long perPlayerQuotaBytes,
		int draftRetentionDays,
		int maxTracingFileMb
) {
	/** Default per-player image budget: 64 MiB. 0 disables the per-player check. */
	public static final long DEFAULT_PER_PLAYER_QUOTA_BYTES = 67_108_864L;
	/** Default client-side local image file size limit (in MiB) for the Tracing Table. */
	public static final int DEFAULT_MAX_TRACING_FILE_MB = 5;

	private static final Logger LOGGER = LoggerFactory.getLogger(EndlessPaintingsMod.MOD_ID + "/config");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	public ServerConfig {
		allowedFrameStyles = sanitizeAllowedFrameStyles(allowedFrameStyles);
	}

	public ServerConfig(long diskQuotaBytes, CreatePermission createPermission, int adminPermissionLevel,
						List<String> allowedFrameStyles, boolean refundPaintOnUndo,
						long perPlayerQuotaBytes, int draftRetentionDays) {
		this(diskQuotaBytes, createPermission, adminPermissionLevel, allowedFrameStyles, refundPaintOnUndo,
				perPlayerQuotaBytes, draftRetentionDays, DEFAULT_MAX_TRACING_FILE_MB);
	}

	public ServerConfig(long diskQuotaBytes, CreatePermission createPermission, int adminPermissionLevel,
						List<String> allowedFrameStyles, boolean refundPaintOnUndo) {
		this(diskQuotaBytes, createPermission, adminPermissionLevel, allowedFrameStyles, refundPaintOnUndo,
				DEFAULT_PER_PLAYER_QUOTA_BYTES, 0);
	}

	public ServerConfig(long diskQuotaBytes, CreatePermission createPermission, int adminPermissionLevel) {
		this(diskQuotaBytes, createPermission, adminPermissionLevel, FrameStyle.allIds(), true);
	}

	public ServerConfig(long diskQuotaBytes, CreatePermission createPermission, int adminPermissionLevel, List<String> allowedFrameStyles) {
		this(diskQuotaBytes, createPermission, adminPermissionLevel, allowedFrameStyles, true);
	}

	public enum CreatePermission {
		ALL,
		OPERATORS,
		CREATIVE_ONLY
	}

	public static ServerConfig defaults() {
		return new ServerConfig(
				536_870_912L, // 512 MiB
				CreatePermission.ALL,
				2,
				FrameStyle.allIds(),
				true,
				DEFAULT_PER_PLAYER_QUOTA_BYTES,
				0,
				DEFAULT_MAX_TRACING_FILE_MB
		);
	}

	public boolean isFrameStyleAllowed(FrameStyle style) {
		return style != null && allowedFrameStyles.contains(style.getSerializedName());
	}

	/**
	 * Validates a frameStyle ID against both the registry and this server's allowedFrameStyles.
	 * Returns empty if the ID does not exist or is forbidden by server config. (Not used by Finish: see FinishPaintingPayload.)
	 */
	public Optional<FrameStyle> validateRequestedFrameStyle(String rawId) {
		Optional<FrameStyle> parsed = FrameStyle.tryByName(rawId);
		if (parsed.isEmpty()) {
			return Optional.empty();
		}
		return isFrameStyleAllowed(parsed.get()) ? parsed : Optional.empty();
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
		List<String> allowedFrames = raw.allowedFrameStyles != null
				? sanitizeAllowedFrameStyles(raw.allowedFrameStyles)
				: def.allowedFrameStyles;
		boolean refundPaintOnUndo = raw.refundPaintOnUndo != null ? raw.refundPaintOnUndo : def.refundPaintOnUndo;
		long perPlayerQuotaBytes = clampLong("perPlayerQuotaBytes", raw.perPlayerQuotaBytes, def.perPlayerQuotaBytes, 0L, 10_737_418_240L);
		int draftRetentionDays = clampInt("draftRetentionDays", raw.draftRetentionDays, def.draftRetentionDays, 0, 36_500);
		int maxTracingFileMb = clampInt("maxTracingFileMb", raw.maxTracingFileMb, def.maxTracingFileMb, 1, 25);
		return new ServerConfig(diskQuotaBytes, createPermission, adminPermissionLevel, allowedFrames, refundPaintOnUndo,
				perPlayerQuotaBytes, draftRetentionDays, maxTracingFileMb);
	}

	private static List<String> sanitizeAllowedFrameStyles(List<String> raw) {
		if (raw == null) {
			return FrameStyle.allIds();
		}
		Set<String> valid = new LinkedHashSet<>();
		for (String entry : raw) {
			Optional<FrameStyle> parsed = FrameStyle.tryByName(entry);
			if (parsed.isPresent()) {
				valid.add(parsed.get().getSerializedName());
			} else if (entry != null) {
				LOGGER.warn("Server config 'allowedFrameStyles' contains unknown style '{}', ignoring", entry);
			}
		}
		if (valid.isEmpty()) {
			LOGGER.warn("Server config 'allowedFrameStyles' had no valid styles, falling back to default '{}'", FrameStyle.DEFAULT.getSerializedName());
			valid.add(FrameStyle.DEFAULT.getSerializedName());
		}
		return Collections.unmodifiableList(new ArrayList<>(valid));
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
		List<String> allowedFrameStyles;
		Boolean refundPaintOnUndo;
		/** Max bytes of stored images per uploader; 0 = no per-player limit. */
		Long perPlayerQuotaBytes;
		/** Delete unfinished-painting drafts not opened for this many days (checked at server start); 0 = never. */
		Integer draftRetentionDays;
		/** Client-side file size limit (in MiB) for local images loaded into the Tracing Table (1..25). */
		Integer maxTracingFileMb;

		static RawConfig from(ServerConfig cfg) {
			RawConfig raw = new RawConfig();
			raw.diskQuotaBytes = cfg.diskQuotaBytes;
			raw.createPermission = cfg.createPermission.name();
			raw.adminPermissionLevel = cfg.adminPermissionLevel;
			raw.allowedFrameStyles = new ArrayList<>(cfg.allowedFrameStyles);
			raw.refundPaintOnUndo = cfg.refundPaintOnUndo;
			raw.perPlayerQuotaBytes = cfg.perPlayerQuotaBytes;
			raw.draftRetentionDays = cfg.draftRetentionDays;
			raw.maxTracingFileMb = cfg.maxTracingFileMb;
			return raw;
		}
	}
}
