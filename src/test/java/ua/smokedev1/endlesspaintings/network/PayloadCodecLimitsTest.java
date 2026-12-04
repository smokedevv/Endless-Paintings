package ua.smokedev1.endlesspaintings.network;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import org.junit.jupiter.api.Test;
import ua.smokedev1.endlesspaintings.network.payload.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 4 Codec & Bounds Tests (T-14):
 * Verifies round-trip encoding of all 8 payloads and strict rejection of oversized fields.
 */
class PayloadCodecLimitsTest {
	private static final String HASH = "0123456789abcdef".repeat(4);

	@Test
	void allEightPayloadsRoundTripCleanly() {
		ByteBuf buf = Unpooled.buffer();
		try {
			RequestPreviewPayload p1 = new RequestPreviewPayload(7, 42, "https://example.com/a.png");
			RequestPreviewPayload.STREAM_CODEC.encode(buf, p1);
			assertEquals(p1, RequestPreviewPayload.STREAM_CODEC.decode(buf));

			ApplyPaintingPayload p2 = new ApplyPaintingPayload(7, "tok_123", (byte) 4, (byte) 1, "Sunset");
			ApplyPaintingPayload.STREAM_CODEC.encode(buf, p2);
			assertEquals(p2, ApplyPaintingPayload.STREAM_CODEC.decode(buf));

			RequestImagePayload p3 = new RequestImagePayload(HASH);
			RequestImagePayload.STREAM_CODEC.encode(buf, p3);
			assertEquals(p3, RequestImagePayload.STREAM_CODEC.decode(buf));

			ImageChunkAckPayload p4 = new ImageChunkAckPayload(HASH, 3);
			ImageChunkAckPayload.STREAM_CODEC.encode(buf, p4);
			assertEquals(p4, ImageChunkAckPayload.STREAM_CODEC.decode(buf));

			PreviewResultPayload p5 = PreviewResultPayload.ok(42, "tok_123", 800, 600, new byte[]{1, 2, 3});
			PreviewResultPayload.STREAM_CODEC.encode(buf, p5);
			PreviewResultPayload d5 = PreviewResultPayload.STREAM_CODEC.decode(buf);
			assertEquals(42, d5.seq());
			assertEquals("tok_123", d5.token());
			assertArrayEquals(new byte[]{1, 2, 3}, d5.thumbnailPng());

			ImageChunkPayload p6 = new ImageChunkPayload(HASH, 0, 2, 30000, new byte[]{9, 8, 7});
			ImageChunkPayload.STREAM_CODEC.encode(buf, p6);
			ImageChunkPayload d6 = ImageChunkPayload.STREAM_CODEC.decode(buf);
			assertEquals(HASH, d6.hash());
			assertArrayEquals(new byte[]{9, 8, 7}, d6.data());

			ImageMissingPayload p7 = new ImageMissingPayload(HASH, ImageMissingPayload.REASON_BANNED);
			ImageMissingPayload.STREAM_CODEC.encode(buf, p7);
			assertEquals(p7, ImageMissingPayload.STREAM_CODEC.decode(buf));

			ImageStatusUpdatePayload p8 = new ImageStatusUpdatePayload(HASH, ImageStatusUpdatePayload.STATUS_AVAILABLE);
			ImageStatusUpdatePayload.STREAM_CODEC.encode(buf, p8);
			assertEquals(p8, ImageStatusUpdatePayload.STREAM_CODEC.decode(buf));
		} finally {
			buf.release();
		}
	}

	@Test
	void oversizedFieldsRejectedByBoundedStreamCodecs() {
		ByteBuf buf = Unpooled.buffer();
		try {
			assertThrows(EncoderException.class, () ->
					RequestPreviewPayload.STREAM_CODEC.encode(buf, new RequestPreviewPayload(1, 1, "https://x.com/" + "a".repeat(3000))));
			assertThrows(EncoderException.class, () ->
					ApplyPaintingPayload.STREAM_CODEC.encode(buf, new ApplyPaintingPayload(1, "t".repeat(128), (byte) 0, (byte) 0, "ok")));
			assertThrows(EncoderException.class, () ->
					ApplyPaintingPayload.STREAM_CODEC.encode(buf, new ApplyPaintingPayload(1, "tok", (byte) 0, (byte) 0, "T".repeat(128))));
			assertThrows(EncoderException.class, () ->
					PreviewResultPayload.STREAM_CODEC.encode(buf, PreviewResultPayload.ok(1, "tok", 100, 100, new byte[80_000])));
			assertThrows(EncoderException.class, () ->
					ImageChunkPayload.STREAM_CODEC.encode(buf, new ImageChunkPayload(HASH, 0, 1, 40_000, new byte[40_000])));
		} finally {
			buf.release();
		}
	}
}
