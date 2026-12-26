package ua.smokedev1.endlesspaintings.client.texture;

import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder;
import ua.smokedev1.endlesspaintings.network.ImageTransferManager;
import ua.smokedev1.endlesspaintings.network.payload.ImageChunkPayload;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;

/**
 * Reassembles S2C ImageChunkPayloads with strict total-size cap, timeout eviction,
 * flow-control ACK generation (every 2 chunks + final), and mandatory SHA-256 verification (T-16).
 */
public final class ChunkReassembler {
	public static final int MAX_REASSEMBLED_BYTES = 8 * 1024 * 1024; // 8 MiB hard client cap
	public static final int MAX_CONCURRENT_ASSEMBLIES = 16;
	public static final long TRANSFER_TIMEOUT_MS = 30_000L;

	private static final class Assembly {
		final String hash;
		final int totalChunks;
		final int totalBytes;
		final byte[][] chunks;
		int receivedCount = 0;
		int receivedBytes = 0;
		long lastChunkMs;

		Assembly(String hash, int totalChunks, int totalBytes, long nowMs) {
			this.hash = hash;
			this.totalChunks = totalChunks;
			this.totalBytes = totalBytes;
			this.chunks = new byte[totalChunks][];
			this.lastChunkMs = nowMs;
		}
	}

	private final Map<String, Assembly> inFlight = new HashMap<>();
	private final LongSupplier clockMs;

	public ChunkReassembler() {
		this(System::currentTimeMillis);
	}

	ChunkReassembler(LongSupplier clockMs) {
		this.clockMs = clockMs;
	}

	/**
	 * Accepts an incoming chunk. Calls ackSender(hash, chunkIndex) per flow-control rules.
	 * Returns verified complete PNG bytes if all chunks arrived AND SHA-256 matches claimed hash.
	 */
	public synchronized Optional<byte[]> onChunk(ImageChunkPayload payload, BiConsumer<String, Integer> ackSender) {
		String hash = payload.hash();
		if (!PaintingData.isValidHash(hash)) {
			return Optional.empty();
		}
		int totalChunks = payload.totalChunks();
		int totalBytes = payload.totalBytes();
		int idx = payload.chunkIndex();
		byte[] data = payload.data();

		if (totalChunks <= 0 || totalChunks > 512 || totalBytes <= 0 || totalBytes > MAX_REASSEMBLED_BYTES
				|| idx < 0 || idx >= totalChunks || data == null || data.length == 0
				|| data.length > ImageChunkPayload.MAX_CHUNK_BYTES) {
			inFlight.remove(hash);
			return Optional.empty();
		}

		long now = clockMs.getAsLong();
		Assembly asm = inFlight.get(hash);
		if (asm == null || asm.totalChunks != totalChunks || asm.totalBytes != totalBytes) {
			// The server streams at most a few images at once; refuse to hold more than 16 partial images in memory
			if (asm == null && inFlight.size() >= MAX_CONCURRENT_ASSEMBLIES) {
				return Optional.empty();
			}
			asm = new Assembly(hash, totalChunks, totalBytes, now);
			inFlight.put(hash, asm);
		}
		asm.lastChunkMs = now;

		if (asm.chunks[idx] == null) {
			if (asm.receivedBytes + data.length > MAX_REASSEMBLED_BYTES) {
				inFlight.remove(hash);
				return Optional.empty();
			}
			asm.chunks[idx] = data;
			asm.receivedBytes += data.length;
			asm.receivedCount++;
		}

		// Flow-control ACK every ACK_INTERVAL (2) chunks AND on final chunk
		if (((idx + 1) % ImageTransferManager.ACK_INTERVAL == 0) || idx == totalChunks - 1) {
			ackSender.accept(hash, idx);
		}

		if (asm.receivedCount < asm.totalChunks) {
			return Optional.empty();
		}

		inFlight.remove(hash);
		ByteArrayOutputStream baos = new ByteArrayOutputStream(asm.receivedBytes);
		for (byte[] part : asm.chunks) {
			if (part == null) {
				return Optional.empty();
			}
			baos.writeBytes(part);
		}
		byte[] full = baos.toByteArray();

		// Mandatory SHA-256 integrity verification (T-16)
		String actualHash = ImageValidatorAndEncoder.sha256Hex(full);
		if (!actualHash.equals(hash)) {
			return Optional.empty();
		}
		return Optional.of(full);
	}

	public synchronized java.util.List<String> evictTimedOut() {
		long now = clockMs.getAsLong();
		java.util.List<String> evicted = new java.util.ArrayList<>();
		Iterator<Map.Entry<String, Assembly>> it = inFlight.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<String, Assembly> e = it.next();
			if ((now - e.getValue().lastChunkMs) > TRANSFER_TIMEOUT_MS) {
				evicted.add(e.getKey());
				it.remove();
			}
		}
		return evicted;
	}

	public synchronized boolean isInFlight(String hash) {
		return inFlight.containsKey(hash);
	}

	public synchronized void cancel(String hash) {
		inFlight.remove(hash);
	}

	public synchronized void clear() {
		inFlight.clear();
	}

	public synchronized int inFlightCount() {
		return inFlight.size();
	}
}
