package ua.smokedev1.endlesspaintings.network;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import org.junit.jupiter.api.Test;
import ua.smokedev1.endlesspaintings.network.payload.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies round-trip encoding of streaming payloads and strict rejection of oversized fields.
 */
class PayloadCodecLimitsTest {
	private static final String HASH = "0123456789abcdef".repeat(4);

	@Test
	void streamingPayloadsRoundTripCleanly() {
		ByteBuf buf = Unpooled.buffer();
		try {
			RequestImagePayload p1 = new RequestImagePayload(HASH);
			RequestImagePayload.STREAM_CODEC.encode(buf, p1);
			assertEquals(p1, RequestImagePayload.STREAM_CODEC.decode(buf));

			ImageChunkAckPayload p2 = new ImageChunkAckPayload(HASH, 3);
			ImageChunkAckPayload.STREAM_CODEC.encode(buf, p2);
			assertEquals(p2, ImageChunkAckPayload.STREAM_CODEC.decode(buf));

			ImageChunkPayload p3 = new ImageChunkPayload(HASH, 0, 2, 30000, new byte[]{9, 8, 7});
			ImageChunkPayload.STREAM_CODEC.encode(buf, p3);
			ImageChunkPayload d3 = ImageChunkPayload.STREAM_CODEC.decode(buf);
			assertEquals(HASH, d3.hash());
			assertArrayEquals(new byte[]{9, 8, 7}, d3.data());

			ImageMissingPayload p4 = new ImageMissingPayload(HASH, ImageMissingPayload.REASON_BANNED);
			ImageMissingPayload.STREAM_CODEC.encode(buf, p4);
			assertEquals(p4, ImageMissingPayload.STREAM_CODEC.decode(buf));

			ImageStatusUpdatePayload p5 = new ImageStatusUpdatePayload(HASH, ImageStatusUpdatePayload.STATUS_AVAILABLE);
			ImageStatusUpdatePayload.STREAM_CODEC.encode(buf, p5);
			assertEquals(p5, ImageStatusUpdatePayload.STREAM_CODEC.decode(buf));
		} finally {
			buf.release();
		}
	}

	@Test
	void oversizedFieldsRejectedByBoundedStreamCodecs() {
		ByteBuf buf = Unpooled.buffer();
		try {
			assertThrows(EncoderException.class, () ->
					FinishPaintingPayload.STREAM_CODEC.encode(buf, new FinishPaintingPayload(1, (byte) 0, "T".repeat(128), new byte[]{1})));
			assertThrows(EncoderException.class, () ->
					ImageChunkPayload.STREAM_CODEC.encode(buf, new ImageChunkPayload(HASH, 0, 1, 40_000, new byte[40_000])));
		} finally {
			buf.release();
		}
	}
}
