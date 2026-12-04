package ua.smokedev1.endlesspaintings.network;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 4 Token & Anti-Dupe Tests (T-13, T-14, T-19):
 * Single-use enforcement, player/pos/container binding, TTL expiration,
 * disconnect/close invalidation, and concurrent race safety.
 */
class PreviewTokenManagerTest {
	private static ImageValidatorAndEncoder.EncodedImage dummyImage() {
		return new ImageValidatorAndEncoder.EncodedImage(
				"a".repeat(64), new byte[]{1, 2, 3}, new byte[]{4, 5}, 64, 64, false
		);
	}

	@Test
	void singleUseAndBindingEnforced() {
		AtomicLong clock = new AtomicLong(1_000L);
		PreviewTokenManager mgr = new PreviewTokenManager(clock::get);

		UUID p1 = UUID.randomUUID();
		UUID p2 = UUID.randomUUID();
		BlockPos pos1 = new BlockPos(10, 64, 10);
		BlockPos pos2 = new BlockPos(20, 64, 20);

		String token = mgr.issue(p1, pos1, 5, dummyImage());
		assertEquals(43, token.length()); // 256-bit base64url

		// Stolen token (wrong player) rejected
		assertTrue(mgr.consumeIfValid(token, p2, pos1, 5).isEmpty());
		// Wrong easel position rejected
		assertTrue(mgr.consumeIfValid(token, p1, pos2, 5).isEmpty());
		// Wrong containerId (forged / closed & reopened menu) rejected
		assertTrue(mgr.consumeIfValid(token, p1, pos1, 6).isEmpty());

		// Valid owner + pos + containerId succeeds ONCE
		Optional<PreviewTokenManager.TokenEntry> first = mgr.consumeIfValid(token, p1, pos1, 5);
		assertTrue(first.isPresent());
		assertEquals(0, mgr.activeCount());

		// Replay / double-apply strictly rejected
		assertTrue(mgr.consumeIfValid(token, p1, pos1, 5).isEmpty());
	}

	@Test
	void expiredAndInvalidatedTokensRejected() {
		AtomicLong clock = new AtomicLong(10_000L);
		PreviewTokenManager mgr = new PreviewTokenManager(clock::get);

		UUID p1 = UUID.randomUUID();
		BlockPos pos = new BlockPos(0, 64, 0);
		String token = mgr.issue(p1, pos, 1, dummyImage());

		// Advance past 120s TTL
		clock.addAndGet(PreviewTokenManager.TOKEN_TTL_MS + 1);
		assertTrue(mgr.consumeIfValid(token, p1, pos, 1).isEmpty());
		assertEquals(0, mgr.activeCount());

		// Issuing a new token invalidates previous; disconnect invalidates active
		String t1 = mgr.issue(p1, pos, 1, dummyImage());
		String t2 = mgr.issue(p1, pos, 1, dummyImage());
		assertEquals(1, mgr.activeCount());
		assertTrue(mgr.consumeIfValid(t1, p1, pos, 1).isEmpty());

		mgr.invalidateForPlayer(p1);
		assertEquals(0, mgr.activeCount());
		assertTrue(mgr.consumeIfValid(t2, p1, pos, 1).isEmpty());
	}

	@Test
	void concurrentConsumeRaceOnlySucceedsOnce() throws Exception {
		PreviewTokenManager mgr = new PreviewTokenManager();
		UUID p1 = UUID.randomUUID();
		BlockPos pos = new BlockPos(5, 70, 5);
		String token = mgr.issue(p1, pos, 9, dummyImage());

		int threads = 16;
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		AtomicInteger successes = new AtomicInteger();
		try {
			List<Callable<Void>> tasks = new ArrayList<>();
			for (int i = 0; i < threads; i++) {
				tasks.add(() -> {
					if (mgr.consumeIfValid(token, p1, pos, 9).isPresent()) {
						successes.incrementAndGet();
					}
					return null;
				});
			}
			for (Future<Void> f : pool.invokeAll(tasks)) {
				f.get();
			}
		} finally {
			pool.shutdownNow();
		}
		assertEquals(1, successes.get(), "Exactly one thread must win token consumption (anti-dupe invariant)");
	}
}
