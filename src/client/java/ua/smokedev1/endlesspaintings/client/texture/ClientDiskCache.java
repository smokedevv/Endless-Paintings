package ua.smokedev1.endlesspaintings.client.texture;

import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaintingData;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Per-server client disk cache (<gameDir>/endless_paintings_cache/<serverId>/<sha256>.png)
 * with LRU eviction bounded by maxDiskCacheBytes.
 */
public final class ClientDiskCache {
	private final Path cacheDir;
	private final long maxBytes;

	public ClientDiskCache(Path cacheDir, long maxBytes) {
		this.cacheDir = cacheDir.toAbsolutePath().normalize();
		this.maxBytes = Math.max(1_048_576L, maxBytes);
		try {
			Files.createDirectories(this.cacheDir);
		} catch (IOException e) {
			EndlessPaintingsMod.LOGGER.warn("Could not create client cache dir {}: {}", this.cacheDir, e.getMessage());
		}
	}

	public Optional<byte[]> get(String hash) {
		if (!PaintingData.isValidHash(hash)) return Optional.empty();
		Path file = resolvePath(hash);
		if (!Files.isRegularFile(file)) return Optional.empty();
		try {
			byte[] data = Files.readAllBytes(file);
			try {
				Files.setLastModifiedTime(file, FileTime.from(Instant.now()));
			} catch (IOException ignored) {
			}
			return Optional.of(data);
		} catch (IOException e) {
			return Optional.empty();
		}
	}

	public synchronized void put(String hash, byte[] pngBytes) {
		if (!PaintingData.isValidHash(hash) || pngBytes == null || pngBytes.length == 0) return;
		if (pngBytes.length > maxBytes) return;
		Path target = resolvePath(hash);
		Path tmp = cacheDir.resolve("." + UUID.randomUUID() + ".tmp");
		try {
			Files.createDirectories(cacheDir);
			Files.write(tmp, pngBytes);
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
			evictIfNeeded();
		} catch (IOException e) {
			EndlessPaintingsMod.LOGGER.warn("Failed to write client cache {}: {}", hash, e.getMessage());
		} finally {
			try {
				Files.deleteIfExists(tmp);
			} catch (IOException ignored) {
			}
		}
	}

	public synchronized void delete(String hash) {
		if (!PaintingData.isValidHash(hash)) return;
		try {
			Files.deleteIfExists(resolvePath(hash));
		} catch (IOException ignored) {
		}
	}

	private Path resolvePath(String hash) {
		Path resolved = cacheDir.resolve(hash + ".png").normalize();
		if (!resolved.startsWith(cacheDir)) {
			throw new SecurityException("Invalid cache path");
		}
		return resolved;
	}

	private void evictIfNeeded() {
		record Entry(Path path, long size, long mtime) {}
		List<Entry> entries = new ArrayList<>();
		long total = 0L;
		try (Stream<Path> s = Files.list(cacheDir)) {
			for (Path p : s.toList()) {
				String name = p.getFileName().toString();
				if (name.endsWith(".png") && Files.isRegularFile(p)) {
					long sz = Files.size(p);
					long mt = Files.getLastModifiedTime(p).toMillis();
					entries.add(new Entry(p, sz, mt));
					total += sz;
				}
			}
		} catch (IOException e) {
			return;
		}
		if (total <= maxBytes) return;

		entries.sort(Comparator.comparingLong(Entry::mtime));
		for (Entry e : entries) {
			if (total <= maxBytes) break;
			try {
				if (Files.deleteIfExists(e.path())) {
					total -= e.size();
				}
			} catch (IOException ignored) {
			}
		}
	}
}
