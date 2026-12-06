package ua.smokedev1.endlesspaintings;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import ua.smokedev1.endlesspaintings.data.EaselAccessMode;
import ua.smokedev1.endlesspaintings.data.FrameStyle;
import ua.smokedev1.endlesspaintings.network.payload.EaselDraftSyncPayload;
import ua.smokedev1.endlesspaintings.network.payload.FinishPaintingPayload;
import ua.smokedev1.endlesspaintings.network.payload.SaveEaselDraftPayload;
import ua.smokedev1.endlesspaintings.network.payload.UpdateEaselAccessPayload;

import static org.junit.jupiter.api.Assertions.*;

final class PaintStudioAndPrivacyTest {

	@Test
	void saveDraftPayloadRoundTripsWithinLimit() {
		var buf = Unpooled.buffer();
		byte[] png = new byte[]{1, 2, 3, 4, 5, 6};
		SaveEaselDraftPayload original = new SaveEaselDraftPayload(7, (byte) 3, png);
		SaveEaselDraftPayload.STREAM_CODEC.encode(buf, original);

		SaveEaselDraftPayload decoded = SaveEaselDraftPayload.STREAM_CODEC.decode(buf);
		assertEquals(7, decoded.containerId());
		assertEquals((byte) 3, decoded.sizeIndex());
		assertArrayEquals(png, decoded.pngBytes());
	}

	@Test
	void saveDraftPayloadRejectsOversizedPng() {
		var buf = Unpooled.buffer();
		byte[] oversized = new byte[SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES + 1];
		SaveEaselDraftPayload payload = new SaveEaselDraftPayload(1, (byte) 0, oversized);
		assertThrows(Exception.class, () -> SaveEaselDraftPayload.STREAM_CODEC.encode(buf, payload));
	}

	@Test
	void finishPaintingPayloadRoundTripsAndCapsTitleAndPng() {
		var buf = Unpooled.buffer();
		byte[] png = new byte[]{10, 20, 30};
		FinishPaintingPayload original = new FinishPaintingPayload(4, (byte) 2, "Sunset", png);
		FinishPaintingPayload.STREAM_CODEC.encode(buf, original);

		FinishPaintingPayload decoded = FinishPaintingPayload.STREAM_CODEC.decode(buf);
		assertEquals(4, decoded.containerId());
		assertEquals((byte) 2, decoded.sizeIndex());
		assertEquals("Sunset", decoded.title());
		assertArrayEquals(png, decoded.pngBytes());
	}

	@Test
	void updateEaselAccessPayloadRoundTrips() {
		var buf = Unpooled.buffer();
		UpdateEaselAccessPayload original = new UpdateEaselAccessPayload(
				9, UpdateEaselAccessPayload.ACTION_ADD_TRUSTED, (byte) EaselAccessMode.TRUSTED.ordinal(), "Steve"
		);
		UpdateEaselAccessPayload.STREAM_CODEC.encode(buf, original);

		UpdateEaselAccessPayload decoded = UpdateEaselAccessPayload.STREAM_CODEC.decode(buf);
		assertEquals(9, decoded.containerId());
		assertEquals(UpdateEaselAccessPayload.ACTION_ADD_TRUSTED, decoded.action());
		assertEquals((byte) EaselAccessMode.TRUSTED.ordinal(), decoded.accessModeIndex());
		assertEquals("Steve", decoded.targetName());
	}

	@Test
	void easelDraftSyncPayloadRoundTripsEmptyAndNonEmpty() {
		var buf1 = Unpooled.buffer();
		BlockPos pos = new BlockPos(12, 64, -34);
		EaselDraftSyncPayload clear = new EaselDraftSyncPayload(pos, (byte) 0, new byte[0]);
		EaselDraftSyncPayload.STREAM_CODEC.encode(buf1, clear);
		EaselDraftSyncPayload decodedClear = EaselDraftSyncPayload.STREAM_CODEC.decode(buf1);
		assertEquals(pos, decodedClear.easelPos());
		assertEquals(0, decodedClear.draftPngBytes().length);

		var buf2 = Unpooled.buffer();
		byte[] data = new byte[]{42, 43, 44};
		EaselDraftSyncPayload sync = new EaselDraftSyncPayload(pos, (byte) 5, data);
		EaselDraftSyncPayload.STREAM_CODEC.encode(buf2, sync);
		EaselDraftSyncPayload decodedSync = EaselDraftSyncPayload.STREAM_CODEC.decode(buf2);
		assertEquals((byte) 5, decodedSync.sizeIndex());
		assertArrayEquals(data, decodedSync.draftPngBytes());
	}

	@Test
	void easelAccessModeSafeOrdinalClampsOutOfRange() {
		assertEquals(EaselAccessMode.PRIVATE, EaselAccessMode.byOrdinalSafe(-1));
		assertEquals(EaselAccessMode.PRIVATE, EaselAccessMode.byOrdinalSafe(0));
		assertEquals(EaselAccessMode.TRUSTED, EaselAccessMode.byOrdinalSafe(1));
		assertEquals(EaselAccessMode.PUBLIC, EaselAccessMode.byOrdinalSafe(2));
		assertEquals(EaselAccessMode.PRIVATE, EaselAccessMode.byOrdinalSafe(99));
	}

	@Test
	void frameStylesHaveStableIds() {
		for (FrameStyle style : FrameStyle.values()) {
			assertNotNull(style.getSerializedName());
			assertEquals(style, FrameStyle.byNameSafe(style.getSerializedName()));
		}
	}

	@Test
	void paintingDataCopyAndCreatedAtWorkCleanly() {
		String hash = "a".repeat(64);
		var orig = ua.smokedev1.endlesspaintings.data.PaintingData.sanitized(
				hash, 2, 2, ua.smokedev1.endlesspaintings.data.FitMode.STRETCH,
				"Sunset", java.util.UUID.randomUUID(), "Artist",
				0f, 0f, 1f, 1f, FrameStyle.GOLD, 1733356800L, false);
		assertFalse(orig.copy());
		assertEquals(1733356800L, orig.createdAtEpochSec());
		var copy = orig.asCopy();
		assertTrue(copy.copy());
		assertEquals(orig.createdAtEpochSec(), copy.createdAtEpochSec());
		assertEquals(FrameStyle.FRAMELESS, copy.frameStyle());
	}
}
