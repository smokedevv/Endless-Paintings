package ua.smokedev1.endlesspaintings.network;

import org.junit.jupiter.api.Test;
import ua.smokedev1.endlesspaintings.network.payload.ImageChunkPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageMissingPayload;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 4 Flow Control & Resilience Tests (T-15, T-15b, T-15c):
 * - Windowed in-flight cap (4) & ACK every 2 chunks
 * - Silent client timeout (10s) frees resources (T-15b)
 * - Many concurrent clients bounded by global cap & fair round-robin (T-15c)
 * - Rate limit & disconnect cleanup (T-15).
 */
class ImageTransferManagerTest {
	private static String makeHash(int id) {
		return String.format("%064x", id);
	}

	@Test
	void fullWindowedTransferWithAcksReassemblesExactBytes() {
		AtomicLong clock = new AtomicLong(1_000L);
		String hash = makeHash(1);
		byte[] original = new byte[ImageTransferManager.CHUNK_SIZE * 6 + 500]; // 7 chunks
		for (int i = 0; i < original.length; i++) original[i] = (byte) (i * 31);

		List<ImageChunkPayload> sentChunks = new ArrayList<>();
		List<ImageMissingPayload> missing = new ArrayList<>();

		ImageTransferManager mgr = new ImageTransferManager(
				h -> false,
				h -> h.equals(hash),
				h -> h.equals(hash) ? Optional.of(original) : Optional.empty(),
				(uuid, chunk) -> sentChunks.add(chunk),
				(uuid, miss) -> missing.add(miss),
				clock::get
		);

		UUID player = UUID.randomUUID();
		mgr.onRequestImage(player, hash);
		assertEquals(1, mgr.activeTransferCount());

		// Tick multiple times WITHOUT sending ACKs -> window stops strictly at MAX_IN_FLIGHT_CHUNKS (4)!
		for (int i = 0; i < 10; i++) {
			mgr.tick();
		}
		assertEquals(ImageTransferManager.MAX_IN_FLIGHT_CHUNKS, sentChunks.size());

		// Send ACK for chunk 1 and chunk 3 -> remaining chunks (4, 5, 6) flow
		mgr.onChunkAck(player, hash, 1);
		mgr.onChunkAck(player, hash, 3);
		for (int i = 0; i < 10; i++) {
			mgr.tick();
		}
		assertEquals(7, sentChunks.size());

		// Final ACK completes & removes active transfer
		mgr.onChunkAck(player, hash, 6);
		assertEquals(0, mgr.activeTransferCount());
		assertTrue(missing.isEmpty());

		ByteArrayOutputStream reassembled = new ByteArrayOutputStream();
		for (ImageChunkPayload c : sentChunks) {
			reassembled.writeBytes(c.data());
		}
		assertArrayEquals(original, reassembled.toByteArray());
	}

	@Test
	void silentClientTimesOutAndReleasesResources() {
		AtomicLong clock = new AtomicLong(5_000L);
		String hash = makeHash(2);
		byte[] data = new byte[ImageTransferManager.CHUNK_SIZE * 8];
		List<ImageChunkPayload> sent = new ArrayList<>();

		ImageTransferManager mgr = new ImageTransferManager(
				h -> false,
				h -> true,
				h -> Optional.of(data),
				(u, c) -> sent.add(c),
				(u, m) -> {},
				clock::get
		);

		UUID silentPlayer = UUID.randomUUID();
		mgr.onRequestImage(silentPlayer, hash);
		mgr.tick();
		mgr.tick();
		assertEquals(4, sent.size());
		assertEquals(1, mgr.activeTransferCount());

		// Advance clock past 10s SILENT_CLIENT_TIMEOUT_MS with zero ACKs
		clock.addAndGet(ImageTransferManager.SILENT_CLIENT_TIMEOUT_MS + 1);
		mgr.tick();

		assertEquals(0, mgr.activeTransferCount(), "Silent client transfer must be evicted and resources freed");
	}

	@Test
	void manyConcurrentClientsBoundedAndFair() {
		AtomicLong clock = new AtomicLong(1_000L);
		byte[] data = new byte[ImageTransferManager.CHUNK_SIZE * 4];
		Map<UUID, Integer> chunksPerPlayer = new HashMap<>();
		List<ImageMissingPayload> rateLimited = new ArrayList<>();

		ImageTransferManager mgr = new ImageTransferManager(
				h -> false,
				h -> true,
				h -> Optional.of(data),
				(u, c) -> chunksPerPlayer.merge(u, 1, Integer::sum),
				(u, m) -> {
					if (m.reason() == ImageMissingPayload.REASON_RATE_LIMITED) rateLimited.add(m);
				},
				clock::get
		);

		// 30 clients request images simultaneously
		List<UUID> players = new ArrayList<>();
		for (int i = 0; i < 30; i++) {
			UUID p = UUID.randomUUID();
			players.add(p);
			mgr.onRequestImage(p, makeHash(100 + i));
		}

		// Active strictly capped at MAX_GLOBAL_ACTIVE = 16; remaining 14 queued
		assertEquals(ImageTransferManager.MAX_GLOBAL_ACTIVE, mgr.activeTransferCount());
		assertEquals(14, mgr.queuedTransferCount());

		// Single tick dispatches at most GLOBAL_CHUNKS_PER_TICK = 16 chunks fairly (1 each across 16 active players)
		mgr.tick();
		int totalDispatched = chunksPerPlayer.values().stream().mapToInt(Integer::intValue).sum();
		assertEquals(ImageTransferManager.GLOBAL_CHUNKS_PER_TICK, totalDispatched);
		assertEquals(16, chunksPerPlayer.size(), "Round-robin must serve all 16 active clients fairly");
		for (int count : chunksPerPlayer.values()) {
			assertTrue(count <= ImageTransferManager.PLAYER_CHUNKS_PER_TICK);
		}
	}

	@Test
	void rateLimitBanAndDisconnectCleanupWork() {
		AtomicLong clock = new AtomicLong(1_000L);
		String bannedHash = makeHash(999);
		byte[] data = new byte[ImageTransferManager.CHUNK_SIZE * 3];
		List<ImageMissingPayload> missing = new ArrayList<>();

		ImageTransferManager mgr = new ImageTransferManager(
				h -> h.equals(bannedHash),
				h -> !h.equals(makeHash(888)),
				h -> Optional.of(data),
				(u, c) -> {},
				(u, m) -> missing.add(m),
				clock::get
		);

		UUID p1 = UUID.randomUUID();
		// Banned & missing responses
		mgr.onRequestImage(p1, bannedHash);
		mgr.onRequestImage(p1, makeHash(888));
		assertEquals(ImageMissingPayload.REASON_BANNED, missing.get(0).reason());
		assertEquals(ImageMissingPayload.REASON_NOT_FOUND, missing.get(1).reason());

		// Exceed 10 req/sec -> rate limited
		for (int i = 0; i < 12; i++) {
			mgr.onRequestImage(p1, makeHash(200 + i));
		}
		assertTrue(missing.stream().anyMatch(m -> m.reason() == ImageMissingPayload.REASON_RATE_LIMITED));

		// Disconnect immediately cleans all active + queued transfers for p1
		assertTrue(mgr.activeTransferCount() > 0);
		mgr.onPlayerDisconnect(p1);
		assertEquals(0, mgr.activeTransferCount());
		assertEquals(0, mgr.queuedTransferCount());
	}
}
