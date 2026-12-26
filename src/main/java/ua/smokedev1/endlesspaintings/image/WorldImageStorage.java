package ua.smokedev1.endlesspaintings.image;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaintingData;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

/**
 * World-scoped deduplicated image storage under <world>/endless_paintings/.
 * All file names are strictly validated 64-char lowercase hex SHA-256 hashes.
 */
public final class WorldImageStorage {
	private static final Logger LOGGER = LoggerFactory.getLogger(EndlessPaintingsMod.MOD_ID + "/storage");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final Type BAN_MAP_TYPE = new TypeToken<Map<String, BanEntry>>() {}.getType();
	private static final Type INDEX_MAP_TYPE = new TypeToken<Map<String, ImageMeta>>() {}.getType();

	public record BanEntry(String reason, String bannedBy, long bannedAtEpochSec) {
	}

	public record ImageMeta(int width, int height, long sizeBytes, String uploaderName, String uploaderUuid, long createdAtEpochSec) {
	}

	public record StorageSummary(int imageCount, long totalBytes, int bannedCount, List<String> hashesNewestFirst) {
	}

	private final Path baseDir;
	private final Path tmpDir;
	private final Path draftsDir;
	private final Path bannedFile;
	private final Path indexFile;
	private final Map<String, BanEntry> banned = new ConcurrentHashMap<>();
	/** Counts ban list changes (guarded by this); banWrittenVersion is the last one saved (guarded by banWriteLock). */
	private long banVersion;
	private long banWrittenVersion;
	private final Object banWriteLock = new Object();
	private final Map<String, ImageMeta> index = new ConcurrentHashMap<>();
	private final AtomicLong totalBytes = new AtomicLong(0L);
	private final Map<String, Long> uploaderBytes = new ConcurrentHashMap<>();
	private static final long INDEX_WRITE_INTERVAL_MS = 5_000L;
	private boolean indexDirty = false;
	/** Images created by a finish that has not been applied yet, and those of them another finish reused meanwhile. */
	private final java.util.Set<String> pendingCreated = new java.util.HashSet<>();
	private final java.util.Set<String> reusedWhilePending = new java.util.HashSet<>();
	private long lastIndexWriteMs = 0L;

	public WorldImageStorage(Path baseDir) {
		this.baseDir = baseDir.toAbsolutePath().normalize();
		this.tmpDir = this.baseDir.resolve(".tmp");
		this.draftsDir = this.baseDir.resolve("drafts");
		this.bannedFile = this.baseDir.resolve("banned.json");
		this.indexFile = this.baseDir.resolve("index.json");
		init();
	}

	private void init() {
		try {
			Files.createDirectories(baseDir);
			Files.createDirectories(tmpDir);
			Files.createDirectories(draftsDir);
			cleanTmpDir();
			loadJsonMap(bannedFile, BAN_MAP_TYPE, banned);
			loadJsonMap(indexFile, INDEX_MAP_TYPE, index);
			rebuildUploaderUsage();
			recomputeDiskUsage();
		} catch (IOException e) {
			LOGGER.error("Failed to initialize image storage at {}: {}", baseDir, e.getMessage());
		}
	}

	private void cleanTmpDir() {
		try (Stream<Path> s = Files.list(tmpDir)) {
			s.forEach(p -> {
				try {
					Files.deleteIfExists(p);
				} catch (IOException ignored) {
				}
			});
		} catch (IOException ignored) {
		}
	}

	private void recomputeDiskUsage() {
		long sum = 0L;
		try (Stream<Path> s = Files.list(baseDir)) {
			for (Path p : s.toList()) {
				String name = p.getFileName().toString();
				if (name.endsWith(".png") && name.length() == 68) {
					String hash = name.substring(0, 64);
					if (PaintingData.isValidHash(hash) && Files.isRegularFile(p)) {
						sum += Files.size(p);
					}
				}
			}
		} catch (IOException e) {
			LOGGER.warn("Could not scan image storage directory {}: {}", baseDir, e.getMessage());
		}
		if (Files.isDirectory(draftsDir)) {
			try (Stream<Path> ds = Files.list(draftsDir)) {
				for (Path p : ds.toList()) {
					if (p.getFileName().toString().endsWith(".png") && Files.isRegularFile(p)) {
						sum += Files.size(p);
					}
				}
			} catch (IOException ignored) {
			}
		}
		totalBytes.set(sum);
	}

	public Path resolveImagePath(String hash) {
		if (!PaintingData.isValidHash(hash)) {
			throw new IllegalArgumentException("Invalid SHA-256 hash");
		}
		Path resolved = baseDir.resolve(hash + ".png").normalize();
		if (!resolved.startsWith(baseDir)) {
			throw new SecurityException("Path traversal blocked");
		}
		return resolved;
	}

	public enum StoreResult {
		CREATED,
		ALREADY_EXISTS,
		QUOTA_EXCEEDED,
		PLAYER_QUOTA_EXCEEDED,
		BANNED;

		public boolean isStored() {
			return this == CREATED || this == ALREADY_EXISTS;
		}
	}

	/** Bytes of stored images per uploader UUID string (drafts are not attributed to a player). */
	public long getUploaderBytes(UUID uploaderUuid) {
		if (uploaderUuid == null) return 0L;
		return uploaderBytes.getOrDefault(uploaderUuid.toString(), 0L);
	}

	private void rebuildUploaderUsage() {
		uploaderBytes.clear();
		for (ImageMeta m : index.values()) {
			if (m != null && m.uploaderUuid() != null && !m.uploaderUuid().isEmpty()) {
				uploaderBytes.merge(m.uploaderUuid(), Math.max(0L, m.sizeBytes()), Long::sum);
			}
		}
	}

	/**
	 * Writes index.json if entries were added since the last write. New images mark the index dirty instead of
	 * rewriting the whole file each time; the server flushes it periodically and on shutdown.
	 */
	public synchronized void flushIndex() {
		if (indexDirty) {
			// Stay dirty if the write fails (disk full), so a later flush retries
			indexDirty = !saveJsonMap(indexFile, index);
		}
	}

	public synchronized boolean storeIfAbsent(String hash, byte[] pngBytes, int width, int height, UUID uploaderUuid, String uploaderName, long diskQuotaBytes) throws IOException {
		return storeIfAbsentDetailed(hash, pngBytes, width, height, uploaderUuid, uploaderName, diskQuotaBytes).isStored();
	}

	public synchronized StoreResult storeIfAbsentDetailed(String hash, byte[] pngBytes, int width, int height, UUID uploaderUuid, String uploaderName, long diskQuotaBytes) throws IOException {
		return storeIfAbsentDetailed(hash, pngBytes, width, height, uploaderUuid, uploaderName, diskQuotaBytes, 0L);
	}

	/**
	 * @param perPlayerQuotaBytes maximum bytes of images attributed to {@code uploaderUuid}; 0 or less disables the check.
	 */
	public synchronized StoreResult storeIfAbsentDetailed(String hash, byte[] pngBytes, int width, int height, UUID uploaderUuid, String uploaderName,
														  long diskQuotaBytes, long perPlayerQuotaBytes) throws IOException {
		Path target = resolveImagePath(hash);
		if (isBanned(hash)) {
			return StoreResult.BANNED; // Ban tombstones survive deletion, so banned content cannot be re-uploaded
		}
		if (Files.exists(target)) {
			if (pendingCreated.contains(hash)) {
				reusedWhilePending.add(hash); // a rollback of the creating finish must not delete it now
			}
			return StoreResult.ALREADY_EXISTS; // Deduplicated
		}
		if (totalBytes.get() + pngBytes.length > diskQuotaBytes) {
			return StoreResult.QUOTA_EXCEEDED; // Disk quota exceeded
		}
		if (perPlayerQuotaBytes > 0L && uploaderUuid != null
				&& getUploaderBytes(uploaderUuid) + pngBytes.length > perPlayerQuotaBytes) {
			return StoreResult.PLAYER_QUOTA_EXCEEDED;
		}

		Path tmp = tmpDir.resolve(UUID.randomUUID() + ".tmp");
		try {
			Files.write(tmp, pngBytes);
			try {
				Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			try {
				Files.deleteIfExists(tmp);
			} catch (IOException ignored) {
			}
		}

		totalBytes.addAndGet(pngBytes.length);
		index.put(hash, new ImageMeta(
				width,
				height,
				pngBytes.length,
				uploaderName != null ? uploaderName : "",
				uploaderUuid != null ? uploaderUuid.toString() : "",
				Instant.now().getEpochSecond()
		));
		if (uploaderUuid != null) {
			uploaderBytes.merge(uploaderUuid.toString(), (long) pngBytes.length, Long::sum);
		}
		indexDirty = true;
		pendingCreated.add(hash);
		reusedWhilePending.remove(hash);
		long now = System.currentTimeMillis();
		if (now - lastIndexWriteMs >= INDEX_WRITE_INTERVAL_MS) {
			lastIndexWriteMs = now;
			flushIndex();
		}
		return StoreResult.CREATED;
	}

	public Optional<byte[]> readImage(String hash) {
		if (!PaintingData.isValidHash(hash) || isBanned(hash)) {
			return Optional.empty();
		}
		Path path = resolveImagePath(hash);
		if (!Files.isRegularFile(path)) {
			return Optional.empty();
		}
		try {
			return Optional.of(Files.readAllBytes(path));
		} catch (IOException e) {
			LOGGER.warn("Failed to read image {}: {}", hash, e.getMessage());
			return Optional.empty();
		}
	}

	public boolean exists(String hash) {
		if (!PaintingData.isValidHash(hash)) return false;
		return Files.isRegularFile(resolveImagePath(hash));
	}

	public boolean isBanned(String hash) {
		return hash != null && banned.containsKey(hash);
	}

	public Optional<BanEntry> getBanEntry(String hash) {
		return Optional.ofNullable(banned.get(hash));
	}

	public Optional<ImageMeta> getMeta(String hash) {
		return Optional.ofNullable(index.get(hash));
	}

	/** Bans in memory and saves the ban list right away. Use {@link #applyBan} + {@link #flushBans} to save later. */
	public boolean ban(String hash, String reason, String bannedBy) {
		if (!applyBan(hash, reason, bannedBy)) return false;
		flushBans();
		return true;
	}

	/** Unbans in memory and saves the ban list right away. Use {@link #applyUnban} + {@link #flushBans} to save later. */
	public boolean unban(String hash) {
		if (!applyUnban(hash)) return false;
		flushBans();
		return true;
	}

	/**
	 * Changes the ban list in memory only, so callers on the server thread see bans and unbans in the order they
	 * were made. Call {@link #flushBans()} afterwards (it may run on another thread) to save the change.
	 */
	public synchronized boolean applyBan(String hash, String reason, String bannedBy) {
		if (!PaintingData.isValidHash(hash)) return false;
		banned.put(hash, new BanEntry(reason == null ? "" : reason, bannedBy == null ? "server" : bannedBy, Instant.now().getEpochSecond()));
		banVersion++;
		return true;
	}

	/** In-memory counterpart of {@link #unban}; see {@link #applyBan}. Returns false if the hash was not banned. */
	public synchronized boolean applyUnban(String hash) {
		if (!PaintingData.isValidHash(hash)) return false;
		boolean removed = banned.remove(hash) != null;
		if (removed) banVersion++;
		return removed;
	}

	/**
	 * Saves the current ban list. Saves run one at a time and each writes the newest state, so a save that
	 * started late never replaces the file with an older list. Returns false if the write failed.
	 */
	public boolean flushBans() {
		synchronized (banWriteLock) {
			Map<String, BanEntry> snapshot;
			long version;
			synchronized (this) {
				snapshot = new LinkedHashMap<>(banned);
				version = banVersion;
			}
			if (version <= banWrittenVersion) return true;
			boolean ok = saveJsonMap(bannedFile, snapshot);
			if (ok) banWrittenVersion = version;
			return ok;
		}
	}

	public Optional<String> resolvePrefix(String prefix) {
		if (prefix == null || prefix.length() < 8) {
			return Optional.empty();
		}
		String lower = prefix.toLowerCase();
		if (PaintingData.isValidHash(lower)) {
			return Optional.of(lower);
		}
		List<String> matches = new ArrayList<>();
		for (String h : index.keySet()) {
			if (h.startsWith(lower)) matches.add(h);
		}
		for (String h : banned.keySet()) {
			if (h.startsWith(lower) && !matches.contains(h)) matches.add(h);
		}
		return matches.size() == 1 ? Optional.of(matches.get(0)) : Optional.empty();
	}

	public StorageSummary getSummary() {
		List<String> hashes = new ArrayList<>(index.keySet());
		hashes.sort(Comparator.comparingLong((String h) -> {
			ImageMeta m = index.get(h);
			return m != null ? m.createdAtEpochSec() : 0L;
		}).reversed());
		return new StorageSummary(hashes.size(), totalBytes.get(), banned.size(), Collections.unmodifiableList(hashes));
	}

	public long getTotalBytes() {
		return totalBytes.get();
	}

	private <V> void loadJsonMap(Path file, Type type, Map<String, V> target) {
		if (!Files.isRegularFile(file)) return;
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			Map<String, V> parsed = GSON.fromJson(reader, type);
			if (parsed != null) {
				for (Map.Entry<String, V> e : parsed.entrySet()) {
					if (PaintingData.isValidHash(e.getKey()) && e.getValue() != null) {
						target.put(e.getKey(), e.getValue());
					}
				}
			}
		} catch (IOException | JsonParseException e) {
			LOGGER.warn("Failed to load {}: {}", file.getFileName(), e.getMessage());
		}
	}

	private boolean saveJsonMap(Path file, Map<String, ?> map) {
		Path tmp = tmpDir.resolve(file.getFileName() + "." + UUID.randomUUID() + ".tmp");
		try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
			GSON.toJson(map, writer);
		} catch (IOException e) {
			LOGGER.error("Failed to write temp {}: {}", file.getFileName(), e.getMessage());
			return false;
		}
		try {
			try {
				Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			LOGGER.error("Failed to commit {}: {}", file.getFileName(), e.getMessage());
			try {
				Files.deleteIfExists(tmp);
			} catch (IOException ignored) {
			}
			return false;
		}
		return true;
	}

	// --- Single-file-per-canvas WIP draft storage (overwritten in place, deleted on finish, never clutters gallery) ---

	private Path resolveDraftPath(UUID draftId) {
		Path resolved = draftsDir.resolve(draftId.toString() + ".png").normalize();
		if (!resolved.startsWith(draftsDir)) {
			throw new SecurityException("Draft path traversal blocked");
		}
		return resolved;
	}

	public synchronized boolean storeDraft(UUID draftId, byte[] pngBytes, long diskQuotaBytes) {
		if (draftId == null || pngBytes == null || pngBytes.length == 0) return false;
		Path tmp = null;
		try {
			Files.createDirectories(draftsDir);
			Path target = resolveDraftPath(draftId);
			long oldSize = Files.isRegularFile(target) ? Files.size(target) : 0L;
			long delta = pngBytes.length - oldSize;
			if (delta > 0 && totalBytes.get() + delta > diskQuotaBytes) {
				return false;
			}
			tmp = tmpDir.resolve("draft_" + draftId + "_" + System.nanoTime() + ".tmp");
			Files.write(tmp, pngBytes);
			try {
				Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
			}
			totalBytes.addAndGet(delta);
			return true;
		} catch (IOException e) {
			LOGGER.warn("Failed to store draft {}: {}", draftId, e.getMessage());
			return false;
		} finally {
			if (tmp != null) {
				try {
					Files.deleteIfExists(tmp);
				} catch (IOException ignored) {
				}
			}
		}
	}

	public synchronized void storeDraft(UUID draftId, byte[] pngBytes) {
		storeDraft(draftId, pngBytes, EndlessPaintingsMod.getServerConfig().diskQuotaBytes());
	}

	public synchronized Optional<byte[]> readDraft(UUID draftId) {
		if (draftId == null) return Optional.empty();
		Path p = resolveDraftPath(draftId);
		if (!Files.isRegularFile(p)) return Optional.empty();
		try {
			byte[] bytes = Files.readAllBytes(p);
			try {
				// Mark as in use so age-based pruning keeps drafts that players still open
				Files.setLastModifiedTime(p, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis()));
			} catch (IOException ignored) {
			}
			return Optional.of(bytes);
		} catch (IOException e) {
			LOGGER.warn("Failed to read draft {}: {}", draftId, e.getMessage());
			return Optional.empty();
		}
	}

	public synchronized void deleteDraft(UUID draftId) {
		if (draftId == null) return;
		try {
			Path p = resolveDraftPath(draftId);
			long size = Files.isRegularFile(p) ? Files.size(p) : 0L;
			if (Files.deleteIfExists(p) && size > 0L) {
				totalBytes.updateAndGet(cur -> Math.max(0L, cur - size));
			}
		} catch (IOException ignored) {
		}
	}

	/**
	 * Permanently deletes a finished painting image from disk, index.json, and banned.json.
	 */
	public synchronized boolean deleteImage(String hash) {
		if (!PaintingData.isValidHash(hash)) return false;
		// The ban entry is intentionally kept as a tombstone: deleting banned content must not make it uploadable again.
		ImageMeta meta = index.remove(hash);
		boolean deletedFile = false;
		long fileSize = 0L;
		try {
			Path path = resolveImagePath(hash);
			fileSize = Files.isRegularFile(path) ? Files.size(path) : 0L;
			deletedFile = Files.deleteIfExists(path);
		} catch (IOException e) {
			LOGGER.warn("Failed to delete image {}: {}", hash, e.getMessage());
		}
		if (deletedFile && fileSize > 0L) {
			long size = fileSize;
			totalBytes.updateAndGet(cur -> Math.max(0L, cur - size));
		}
		if (meta != null) {
			if (meta.uploaderUuid() != null && !meta.uploaderUuid().isEmpty()) {
				long size = Math.max(0L, meta.sizeBytes());
				uploaderBytes.computeIfPresent(meta.uploaderUuid(), (k, v) -> v - size <= 0L ? null : v - size);
			}
			indexDirty = true;
			flushIndex();
		}
		return meta != null || deletedFile;
	}

	/** The finish that created {@code hash} was applied: the image is in use. */
	public synchronized void commitCreated(String hash) {
		pendingCreated.remove(hash);
		reusedWhilePending.remove(hash);
	}

	/**
	 * The finish that created {@code hash} failed. Deletes the image unless another finish reused it in the meantime.
	 */
	public synchronized void rollbackCreated(String hash) {
		pendingCreated.remove(hash);
		if (reusedWhilePending.remove(hash)) {
			return;
		}
		deleteImage(hash);
	}

	/** Overwrites an existing draft file; does nothing if the draft was deleted (finished) or never written. */
	public synchronized boolean overwriteDraftIfExists(UUID draftId, byte[] pngBytes, long diskQuotaBytes) {
		if (draftId == null || !Files.isRegularFile(draftsDir.resolve(draftId + ".png"))) return false;
		return storeDraft(draftId, pngBytes, diskQuotaBytes);
	}

	public record PruneResult(int files, long bytes) {
	}

	/**
	 * Deletes draft files not written or read for longer than {@code maxAgeMillis}. Reading a draft refreshes its
	 * timestamp, so drafts still in use are kept.
	 */
	public synchronized PruneResult pruneDrafts(long maxAgeMillis) {
		if (maxAgeMillis <= 0L || !Files.isDirectory(draftsDir)) return new PruneResult(0, 0L);
		long cutoff = System.currentTimeMillis() - maxAgeMillis;
		int files = 0;
		long bytes = 0L;
		try (Stream<Path> s = Files.list(draftsDir)) {
			for (Path p : s.toList()) {
				if (!p.getFileName().toString().endsWith(".png") || !Files.isRegularFile(p)) continue;
				try {
					if (Files.getLastModifiedTime(p).toMillis() >= cutoff) continue;
					long size = Files.size(p);
					if (Files.deleteIfExists(p)) {
						files++;
						bytes += size;
					}
				} catch (IOException e) {
					LOGGER.warn("Failed to prune draft {}: {}", p.getFileName(), e.getMessage());
				}
			}
		} catch (IOException e) {
			LOGGER.warn("Could not scan drafts directory {}: {}", draftsDir, e.getMessage());
		}
		long removed = bytes;
		totalBytes.updateAndGet(cur -> Math.max(0L, cur - removed));
		return new PruneResult(files, bytes);
	}
}
