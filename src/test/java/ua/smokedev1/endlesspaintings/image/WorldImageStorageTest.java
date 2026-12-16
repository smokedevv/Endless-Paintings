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

	@Test
	void deletingBannedImageKeepsBanAndBlocksReupload(@TempDir Path tempDir) throws Exception {
		WorldImageStorage storage = new WorldImageStorage(tempDir);
		byte[] bytes = new byte[1024];
		UUID player = UUID.randomUUID();
		assertTrue(storage.storeIfAbsent(HASH_1, bytes, 64, 64, player, "p", 1_000_000));
		assertTrue(storage.ban(HASH_1, "spam", "admin"));
		assertTrue(storage.deleteImage(HASH_1));
		assertFalse(storage.exists(HASH_1));
		assertEquals(0, storage.getTotalBytes());
		assertTrue(storage.isBanned(HASH_1));
		assertEquals(WorldImageStorage.StoreResult.BANNED,
				storage.storeIfAbsentDetailed(HASH_1, bytes, 64, 64, player, "p", 1_000_000));
		assertFalse(storage.exists(HASH_1));
	}

	@Test
	void enforcesPerPlayerQuotaAndReleasesItOnDelete(@TempDir Path tempDir) throws Exception {
		WorldImageStorage storage = new WorldImageStorage(tempDir);
		byte[] bytes = new byte[1024];
		UUID alice = UUID.randomUUID();
		UUID bob = UUID.randomUUID();
		assertEquals(WorldImageStorage.StoreResult.CREATED,
				storage.storeIfAbsentDetailed(HASH_1, bytes, 64, 64, alice, "alice", 1_000_000, 1500));
		assertEquals(WorldImageStorage.StoreResult.PLAYER_QUOTA_EXCEEDED,
				storage.storeIfAbsentDetailed(HASH_2, bytes, 64, 64, alice, "alice", 1_000_000, 1500));
		// Another player is not affected
		assertEquals(WorldImageStorage.StoreResult.CREATED,
				storage.storeIfAbsentDetailed(HASH_2, bytes, 64, 64, bob, "bob", 1_000_000, 1500));
		assertTrue(storage.deleteImage(HASH_1));
		assertEquals(0, storage.getUploaderBytes(alice));

		// Usage is rebuilt from index.json after a restart
		storage.flushIndex();
		WorldImageStorage reloaded = new WorldImageStorage(tempDir);
		assertEquals(1024, reloaded.getUploaderBytes(bob));
	}

	@Test
	void prunesOnlyStaleDrafts(@TempDir Path tempDir) throws Exception {
		WorldImageStorage storage = new WorldImageStorage(tempDir);
		UUID oldDraft = UUID.randomUUID();
		UUID freshDraft = UUID.randomUUID();
		assertTrue(storage.storeDraft(oldDraft, new byte[100], 1_000_000));
		assertTrue(storage.storeDraft(freshDraft, new byte[100], 1_000_000));
		java.nio.file.Files.setLastModifiedTime(tempDir.resolve("drafts").resolve(oldDraft + ".png"),
				java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 40L * 24 * 3600 * 1000));
		WorldImageStorage.PruneResult r = storage.pruneDrafts(30L * 24 * 3600 * 1000);
		assertEquals(1, r.files());
		assertTrue(storage.readDraft(oldDraft).isEmpty());
		assertTrue(storage.readDraft(freshDraft).isPresent());
		assertEquals(100, storage.getTotalBytes());
	}
}
