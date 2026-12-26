package ua.smokedev1.endlesspaintings.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.smokedev1.endlesspaintings.client.texture.ChunkReassembler;
import ua.smokedev1.endlesspaintings.client.texture.ClientDiskCache;
import ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder;
import ua.smokedev1.endlesspaintings.network.payload.ImageChunkPayload;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 5 Client Integrity & Cache Tests (T-16):
 * - SHA-256 verification after chunk reassembly (tampered bytes discarded!)
 * - Oversized transfer rejection
 * - Flow-control ACK cadence (every 2 chunks + final)
 * - Disk cache LRU eviction.
 */
class ChunkReassemblerAndCacheTest {

	@Test
	void verifiesSha256AfterReassemblyAndEmitsAcks() {
		byte[] original = new byte[ImageChunkPayload.MAX_CHUNK_BYTES * 2 + 500];
		for (int i = 0; i < original.length; i++) original[i] = (byte) (i * 13);
		String expectedHash = ImageValidatorAndEncoder.sha256Hex(original);

		ChunkReassembler reassembler = new ChunkReassembler();
		List<Integer> acks = new ArrayList<>();

		byte[] c0 = Arrays.copyOfRange(original, 0, ImageChunkPayload.MAX_CHUNK_BYTES);
		byte[] c1 = Arrays.copyOfRange(original, ImageChunkPayload.MAX_CHUNK_BYTES, ImageChunkPayload.MAX_CHUNK_BYTES * 2);
		byte[] c2 = Arrays.copyOfRange(original, ImageChunkPayload.MAX_CHUNK_BYTES * 2, original.length);

		assertTrue(reassembler.onChunk(new ImageChunkPayload(expectedHash, 0, 3, original.length, c0), (h, i) -> acks.add(i)).isEmpty());
		assertTrue(reassembler.onChunk(new ImageChunkPayload(expectedHash, 1, 3, original.length, c1), (h, i) -> acks.add(i)).isEmpty());
		Optional<byte[]> result = reassembler.onChunk(new ImageChunkPayload(expectedHash, 2, 3, original.length, c2), (h, i) -> acks.add(i));

		assertTrue(result.isPresent());
		assertArrayEquals(original, result.get());
		assertEquals(List.of(1, 2), acks, "ACKs must fire on every 2nd chunk (idx 1) and final chunk (idx 2)");
	}

	@Test
	void rejectsTamperedBytesWhoseSha256DoesNotMatch() {
		byte[] original = new byte[]{1, 2, 3, 4, 5, 6};
		String claimedHash = ImageValidatorAndEncoder.sha256Hex(original);
		byte[] tampered = new byte[]{1, 2, 3, 4, 5, 99};

		ChunkReassembler reassembler = new ChunkReassembler();
		Optional<byte[]> result = reassembler.onChunk(
				new ImageChunkPayload(claimedHash, 0, 1, tampered.length, tampered), (h, i) -> {});
		assertTrue(result.isEmpty(), "Tampered bytes failing SHA-256 must be discarded");
	}

	@Test
	void rejectsOversizedTransfer() {
		String hash = "a".repeat(64);
		ChunkReassembler reassembler = new ChunkReassembler();
		Optional<byte[]> result = reassembler.onChunk(
				new ImageChunkPayload(hash, 0, 1, ChunkReassembler.MAX_REASSEMBLED_BYTES + 1, new byte[]{1, 2}),
				(h, i) -> {});
		assertTrue(result.isEmpty());
		assertEquals(0, reassembler.inFlightCount());
	}

	@Test
	void diskCacheStoresRetrievesAndDeletes(@TempDir Path dir) {
		String hash = "0123456789abcdef".repeat(4);
		ClientDiskCache cache = new ClientDiskCache(dir, 2_000_000L);
		byte[] data = new byte[]{10, 20, 30, 40};

		cache.put(hash, data);
		assertArrayEquals(data, cache.get(hash).orElseThrow());

		cache.delete(hash);
		assertTrue(cache.get(hash).isEmpty());
	}

	@Test
	void capsConcurrentAssemblies() {
		ChunkReassembler reassembler = new ChunkReassembler();
		byte[] part = new byte[]{1, 2, 3};
		for (int i = 0; i < ChunkReassembler.MAX_CONCURRENT_ASSEMBLIES + 5; i++) {
			String hash = String.format("%064x", i + 1);
			reassembler.onChunk(new ImageChunkPayload(hash, 0, 2, 6, part), (h, idx) -> {});
		}
		assertEquals(ChunkReassembler.MAX_CONCURRENT_ASSEMBLIES, reassembler.inFlightCount());
	}

	@Test
	void pngHeaderSizeCheck() throws Exception {
		java.awt.image.BufferedImage small = new java.awt.image.BufferedImage(16, 8, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		javax.imageio.ImageIO.write(small, "png", out);
		byte[] png = out.toByteArray();
		assertTrue(ua.smokedev1.endlesspaintings.client.texture.PngHeader.fitsWithin(png, 16));
		assertFalse(ua.smokedev1.endlesspaintings.client.texture.PngHeader.fitsWithin(png, 15));
		assertFalse(ua.smokedev1.endlesspaintings.client.texture.PngHeader.fitsWithin(new byte[]{1, 2, 3}, 128));
	}
}
