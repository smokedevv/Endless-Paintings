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
	void banAndUnbanApplyInOrderAndSaveTheNewestState(@TempDir Path tempDir) throws Exception {
		WorldImageStorage storage = new WorldImageStorage(tempDir);
		// Ban then unban at once, as two commands in one tick: memory follows the order at once
		assertTrue(storage.applyBan(HASH_1, "spam", "admin"));
		assertTrue(storage.isBanned(HASH_1));
		assertTrue(storage.applyUnban(HASH_1));
		assertFalse(storage.isBanned(HASH_1));
		assertFalse(storage.applyUnban(HASH_1));
		// Nothing is saved until a flush; the flush saves the newest state (not banned)
		assertTrue(storage.applyBan(HASH_2, "other", "admin"));
		assertTrue(storage.flushBans());
		WorldImageStorage reloaded = new WorldImageStorage(tempDir);
		assertFalse(reloaded.isBanned(HASH_1));
		assertTrue(reloaded.isBanned(HASH_2));
		// A change without a flush is not on disk yet; a later flush writes it, and a repeated flush is a no-op
		assertTrue(storage.applyUnban(HASH_2));
		assertTrue(new WorldImageStorage(tempDir).isBanned(HASH_2));
		assertTrue(storage.flushBans());
		assertTrue(storage.flushBans());
		assertFalse(new WorldImageStorage(tempDir).isBanned(HASH_2));
	}

	@Test
	void concurrentFlushesNeverLeaveAnOlderBanList(@TempDir Path tempDir) throws Exception {
		WorldImageStorage storage = new WorldImageStorage(tempDir);
		java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
		try {
			for (int i = 0; i < 50; i++) {
				if (i % 2 == 0) storage.applyBan(HASH_1, "r", "admin");
				else storage.applyUnban(HASH_1);
				pool.submit(storage::flushBans);
			}
			// Last change is an unban (i = 49)
			pool.shutdown();
			assertTrue(pool.awaitTermination(30, java.util.concurrent.TimeUnit.SECONDS));
		} finally {
			pool.shutdownNow();
		}
		assertFalse(new WorldImageStorage(tempDir).isBanned(HASH_1));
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

	@Test
	void rollbackKeepsImageReusedByAnotherFinish(@TempDir Path tempDir) throws Exception {
		WorldImageStorage storage = new WorldImageStorage(tempDir);
		byte[] bytes = new byte[512];
		UUID a = UUID.randomUUID();
		UUID b = UUID.randomUUID();
		assertEquals(WorldImageStorage.StoreResult.CREATED,
				storage.storeIfAbsentDetailed(HASH_1, bytes, 64, 64, a, "a", 1_000_000));
		assertEquals(WorldImageStorage.StoreResult.ALREADY_EXISTS,
				storage.storeIfAbsentDetailed(HASH_1, bytes, 64, 64, b, "b", 1_000_000));
		storage.rollbackCreated(HASH_1); // A's finish failed after B reused the image
		assertTrue(storage.exists(HASH_1));
	}

	@Test
	void rollbackDeletesUnusedImageButCommitProtectsIt(@TempDir Path tempDir) throws Exception {
		WorldImageStorage storage = new WorldImageStorage(tempDir);
		byte[] bytes = new byte[512];
		UUID a = UUID.randomUUID();
		storage.storeIfAbsentDetailed(HASH_1, bytes, 64, 64, a, "a", 1_000_000);
		storage.rollbackCreated(HASH_1);
		assertFalse(storage.exists(HASH_1));
		assertEquals(0, storage.getTotalBytes());

		storage.storeIfAbsentDetailed(HASH_2, bytes, 64, 64, a, "a", 1_000_000);
		storage.commitCreated(HASH_2);
		// A later finish of the same image that reuses it and then fails must not delete it
		storage.storeIfAbsentDetailed(HASH_2, bytes, 64, 64, a, "a", 1_000_000);
		assertTrue(storage.exists(HASH_2));
	}

	@Test
	void lateDraftOnlyOverwritesExistingDraft(@TempDir Path tempDir) throws Exception {
		WorldImageStorage storage = new WorldImageStorage(tempDir);
		UUID existing = UUID.randomUUID();
		UUID finished = UUID.randomUUID();
		assertTrue(storage.storeDraft(existing, new byte[10], 1_000_000));
		assertTrue(storage.overwriteDraftIfExists(existing, new byte[20], 1_000_000));
		assertEquals(20, storage.readDraft(existing).orElseThrow().length);
		assertFalse(storage.overwriteDraftIfExists(finished, new byte[20], 1_000_000));
		assertTrue(storage.readDraft(finished).isEmpty());
	}
}
