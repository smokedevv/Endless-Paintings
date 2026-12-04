package ua.smokedev1.endlesspaintings.image;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WorldImageStorageTest {
	private static final String HASH_1 = "0123456789abcdef".repeat(4);
	private static final String HASH_2 = "fedcba9876543210".repeat(4);

	@Test
	void rejectsPathTraversalHashes(@TempDir Path tempDir) {
		WorldImageStorage storage = new WorldImageStorage(tempDir);
		assertThrows(IllegalArgumentException.class, () -> storage.resolveImagePath("../../server.properties"));
		assertThrows(IllegalArgumentException.class, () -> storage.resolveImagePath("abc"));
		assertThrows(IllegalArgumentException.class, () -> storage.resolveImagePath("A".repeat(64))); // uppercase rejected
	}

	@Test
	void deduplicatesAndEnforcesQuotaAndBans(@TempDir Path tempDir) throws Exception {
		WorldImageStorage storage = new WorldImageStorage(tempDir);
		byte[] bytes = new byte[1024];
		UUID player = UUID.randomUUID();

		assertTrue(storage.storeIfAbsent(HASH_1, bytes, 64, 64, player, "smokedev1", 1500));
		assertEquals(1024, storage.getTotalBytes());

		// Second store of same hash deduplicates without consuming more quota
		assertTrue(storage.storeIfAbsent(HASH_1, bytes, 64, 64, player, "smokedev1", 1500));
		assertEquals(1024, storage.getTotalBytes());

		// Different hash exceeding quota is rejected
		assertFalse(storage.storeIfAbsent(HASH_2, bytes, 64, 64, player, "smokedev1", 1500));
		assertFalse(storage.exists(HASH_2));

		// Ban hides image from readImage; unban restores it
		assertTrue(storage.readImage(HASH_1).isPresent());
		assertTrue(storage.ban(HASH_1, "test reason", "admin"));
		assertTrue(storage.isBanned(HASH_1));
		assertTrue(storage.readImage(HASH_1).isEmpty());
		assertTrue(storage.unban(HASH_1));
		assertTrue(storage.readImage(HASH_1).isPresent());
	}
}
