package ua.smokedev1.endlesspaintings.network;

import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.network.payload.ImageChunkPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageMissingPayload;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Flow-controlled, fair, bounded S2C image chunk transfer scheduler.
 * - Windowed in-flight cap: MAX_IN_FLIGHT_CHUNKS = 4 per active transfer
 * - Client ACKs every ACK_INTERVAL = 2 chunks (and on final chunk)
 * - Global concurrency cap: MAX_GLOBAL_ACTIVE = 16, bounded global queue MAX_GLOBAL_QUEUE = 64
 * - Per-player active cap: MAX_ACTIVE_PER_PLAYER = 2, rate limit 10 requests/sec
 * - Global tick budget: GLOBAL_CHUNKS_PER_TICK = 16 (round-robin), PLAYER_CHUNKS_PER_TICK = 2
 * - Silent client timeout: SILENT_CLIENT_TIMEOUT_MS = 10_000 ms -> cancels & frees resources
 * - Immediate cleanup on player disconnect.
 */
public final class ImageTransferManager {
	public static final int CHUNK_SIZE = ImageChunkPayload.MAX_CHUNK_BYTES;
	public static final int MAX_IN_FLIGHT_CHUNKS = 4;
	public static final int ACK_INTERVAL = 2;
	public static final int MAX_ACTIVE_PER_PLAYER = 2;
	public static final int MAX_GLOBAL_ACTIVE = 16;
	public static final int MAX_GLOBAL_QUEUE = 64;
	public static final int MAX_QUEUE_PER_PLAYER = 8;
	public static final int GLOBAL_CHUNKS_PER_TICK = 16;
	public static final int PLAYER_CHUNKS_PER_TICK = 2;
	public static final long SILENT_CLIENT_TIMEOUT_MS = 10_000L;
	public static final long MAX_TOTAL_TRANSFER_MS = 60_000L;
	public static final int MAX_REQUESTS_PER_SEC = 10;

	public record TransferKey(UUID playerUuid, String hash) {
	}

	private static final class ActiveTransfer {
		final UUID playerUuid;
		final String hash;
		final byte[] imageBytes;
		final int totalChunks;
		final long startedAtMs;
		int nextChunkToSend = 0;
		int lastAckedChunk = -1;
		long lastActivityMs;

		ActiveTransfer(UUID playerUuid, String hash, byte[] imageBytes, long nowMs) {
			this.playerUuid = playerUuid;
			this.hash = hash;
			this.imageBytes = imageBytes;
			this.totalChunks = Math.max(1, (imageBytes.length + CHUNK_SIZE - 1) / CHUNK_SIZE);
			this.startedAtMs = nowMs;
			this.lastActivityMs = nowMs;
		}

		boolean canSendMore() {
			if (nextChunkToSend >= totalChunks) {
				return false;
			}
			int inFlight = nextChunkToSend - (lastAckedChunk + 1);
			return inFlight < MAX_IN_FLIGHT_CHUNKS;
		}

		boolean isAwaitingFinalAckOnly() {
			return nextChunkToSend >= totalChunks && lastAckedChunk < totalChunks - 1;
		}
	}

	private final Predicate<String> banChecker;
	private final Predicate<String> existsChecker;
	private final Function<String, Optional<byte[]>> imageLoader;
	private final BiConsumer<UUID, ImageChunkPayload> chunkSender;
	private final BiConsumer<UUID, ImageMissingPayload> missingSender;
	private final LongSupplier clockMs;

	private final List<ActiveTransfer> activeTransfers = new ArrayList<>();
	private final Deque<TransferKey> pendingQueue = new ArrayDeque<>();
	private final Map<UUID, Deque<Long>> requestTimestamps = new HashMap<>();
	private int roundRobinCursor = 0;

	public ImageTransferManager(
			Predicate<String> banChecker,
			Predicate<String> existsChecker,
			Function<String, Optional<byte[]>> imageLoader,
			BiConsumer<UUID, ImageChunkPayload> chunkSender,
			BiConsumer<UUID, ImageMissingPayload> missingSender,
			LongSupplier clockMs
	) {
		this.banChecker = banChecker;
		this.existsChecker = existsChecker;
		this.imageLoader = imageLoader;
		this.chunkSender = chunkSender;
		this.missingSender = missingSender;
		this.clockMs = clockMs;
	}

	public synchronized void onRequestImage(UUID playerUuid, String hash) {
		if (!PaintingData.isValidHash(hash)) {
			return;
		}
		long now = clockMs.getAsLong();
		if (!allowRequestRate(playerUuid, now)) {
			missingSender.accept(playerUuid, new ImageMissingPayload(hash, ImageMissingPayload.REASON_RATE_LIMITED));
			return;
		}
		if (banChecker.test(hash)) {
			missingSender.accept(playerUuid, new ImageMissingPayload(hash, ImageMissingPayload.REASON_BANNED));
			return;
		}
		if (!existsChecker.test(hash)) {
			missingSender.accept(playerUuid, new ImageMissingPayload(hash, ImageMissingPayload.REASON_NOT_FOUND));
			return;
		}

		// Deduplicate if already active or queued for this player
		TransferKey key = new TransferKey(playerUuid, hash);
		if (isAlreadyActive(playerUuid, hash) || pendingQueue.contains(key)) {
			return;
		}

		if (activeTransfers.size() < MAX_GLOBAL_ACTIVE && countActiveForPlayer(playerUuid) < MAX_ACTIVE_PER_PLAYER) {
			startTransferNow(playerUuid, hash, now);
			return;
		}

		if (pendingQueue.size() >= MAX_GLOBAL_QUEUE || countQueuedForPlayer(playerUuid) >= MAX_QUEUE_PER_PLAYER) {
			missingSender.accept(playerUuid, new ImageMissingPayload(hash, ImageMissingPayload.REASON_RATE_LIMITED));
			return;
		}
		pendingQueue.addLast(key);
	}

	private int countQueuedForPlayer(UUID playerUuid) {
		int c = 0;
		for (TransferKey k : pendingQueue) {
			if (k.playerUuid().equals(playerUuid)) c++;
		}
		return c;
	}

	public synchronized void onChunkAck(UUID playerUuid, String hash, int ackedChunkIndex) {
		if (!PaintingData.isValidHash(hash) || ackedChunkIndex < 0) {
			return;
		}
		long now = clockMs.getAsLong();
		for (int i = 0; i < activeTransfers.size(); i++) {
			ActiveTransfer t = activeTransfers.get(i);
			if (t.playerUuid.equals(playerUuid) && t.hash.equals(hash)) {
				int clamped = Math.min(ackedChunkIndex, t.totalChunks - 1);
				if (clamped > t.lastAckedChunk) {
					t.lastAckedChunk = clamped;
					t.lastActivityMs = now;
				}
				if (t.lastAckedChunk >= t.totalChunks - 1) {
					activeTransfers.remove(i);
					promoteFromQueue(now);
				}
				return;
			}
		}
	}

	public synchronized void tick() {
		long now = clockMs.getAsLong();

		// 1. Evict silent / stalled / overly-long transfers (T-15b)
		Iterator<ActiveTransfer> it = activeTransfers.iterator();
		while (it.hasNext()) {
			ActiveTransfer t = it.next();
			if ((now - t.lastActivityMs) > SILENT_CLIENT_TIMEOUT_MS || (now - t.startedAtMs) > MAX_TOTAL_TRANSFER_MS) {
				it.remove();
			}
		}

		// 2. Promote queued transfers if capacity is available
		promoteFromQueue(now);

		if (activeTransfers.isEmpty()) {
			return;
		}

		// 3. Round-robin fair dispatch within global & per-player tick budgets (T-15c)
		int globalSent = 0;
		Map<UUID, Integer> sentPerPlayer = new HashMap<>();
		int n = activeTransfers.size();
		if (roundRobinCursor >= n) {
			roundRobinCursor = 0;
		}

		boolean progressed = true;
		while (globalSent < GLOBAL_CHUNKS_PER_TICK && progressed) {
			progressed = false;
			for (int visited = 0; visited < n && globalSent < GLOBAL_CHUNKS_PER_TICK; visited++) {
				int idx = (roundRobinCursor + visited) % n;
				ActiveTransfer t = activeTransfers.get(idx);
				int playerSent = sentPerPlayer.getOrDefault(t.playerUuid, 0);
				if (playerSent >= PLAYER_CHUNKS_PER_TICK || !t.canSendMore()) {
					continue;
				}
				sendNextChunk(t);
				sentPerPlayer.put(t.playerUuid, playerSent + 1);
				globalSent++;
				progressed = true;
			}
			roundRobinCursor = (roundRobinCursor + 1) % n;
		}
	}

	public synchronized void onPlayerDisconnect(UUID playerUuid) {
		activeTransfers.removeIf(t -> t.playerUuid.equals(playerUuid));
		pendingQueue.removeIf(k -> k.playerUuid().equals(playerUuid));
		requestTimestamps.remove(playerUuid);
		promoteFromQueue(clockMs.getAsLong());
	}

	public synchronized void cancelHash(String hash) {
		activeTransfers.removeIf(t -> t.hash.equals(hash));
		pendingQueue.removeIf(k -> k.hash().equals(hash));
	}

	public synchronized void clearAll() {
		activeTransfers.clear();
		pendingQueue.clear();
		requestTimestamps.clear();
		roundRobinCursor = 0;
	}

	public synchronized int activeTransferCount() {
		return activeTransfers.size();
	}

	public synchronized int queuedTransferCount() {
		return pendingQueue.size();
	}

	private void startTransferNow(UUID playerUuid, String hash, long now) {
		Optional<byte[]> loaded = imageLoader.apply(hash);
		if (loaded.isEmpty()) {
			missingSender.accept(playerUuid, new ImageMissingPayload(hash, ImageMissingPayload.REASON_NOT_FOUND));
			return;
		}
		activeTransfers.add(new ActiveTransfer(playerUuid, hash, loaded.get(), now));
	}

	private void promoteFromQueue(long now) {
		if (pendingQueue.isEmpty() || activeTransfers.size() >= MAX_GLOBAL_ACTIVE) {
			return;
		}
		Iterator<TransferKey> it = pendingQueue.iterator();
		while (it.hasNext() && activeTransfers.size() < MAX_GLOBAL_ACTIVE) {
			TransferKey key = it.next();
			if (countActiveForPlayer(key.playerUuid()) >= MAX_ACTIVE_PER_PLAYER) {
				continue;
			}
			it.remove();
			if (banChecker.test(key.hash())) {
				missingSender.accept(key.playerUuid(), new ImageMissingPayload(key.hash(), ImageMissingPayload.REASON_BANNED));
				continue;
			}
			startTransferNow(key.playerUuid(), key.hash(), now);
		}
	}

	private void sendNextChunk(ActiveTransfer t) {
		int idx = t.nextChunkToSend++;
		int start = idx * CHUNK_SIZE;
		int end = Math.min(t.imageBytes.length, start + CHUNK_SIZE);
		byte[] slice = Arrays.copyOfRange(t.imageBytes, start, end);
		chunkSender.accept(t.playerUuid, new ImageChunkPayload(t.hash, idx, t.totalChunks, t.imageBytes.length, slice));
	}

	private boolean allowRequestRate(UUID playerUuid, long nowMs) {
		Deque<Long> window = requestTimestamps.computeIfAbsent(playerUuid, k -> new ArrayDeque<>());
		while (!window.isEmpty() && (nowMs - window.peekFirst()) > 1_000L) {
			window.pollFirst();
		}
		if (window.size() >= MAX_REQUESTS_PER_SEC) {
			return false;
		}
		window.addLast(nowMs);
		return true;
	}

	private boolean isAlreadyActive(UUID playerUuid, String hash) {
		for (ActiveTransfer t : activeTransfers) {
			if (t.playerUuid.equals(playerUuid) && t.hash.equals(hash)) {
				return true;
			}
		}
		return false;
	}

	private int countActiveForPlayer(UUID playerUuid) {
		int count = 0;
		for (ActiveTransfer t : activeTransfers) {
			if (t.playerUuid.equals(playerUuid)) {
				count++;
			}
		}
		return count;
	}
}
