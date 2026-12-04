package ua.smokedev1.endlesspaintings.entity;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.PaintingData;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * T-18: Verifies that corrupted CustomPaintingEntity NBT never throws or crashes chunk loading
 * and is safely sanitized to valid fallbacks.
 */
class PaintingEntityNbtAndDataTest {

	private static final String VALID_HASH = "a".repeat(64);

	@Test
	void validNbtRoundTripPreservesAllFields() {
		UUID author = UUID.randomUUID();
		CompoundTag tag = new CompoundTag();
		tag.putByte("facing", (byte) Direction.EAST.get2DDataValue());
		tag.putString("PaintingHash", VALID_HASH);
		tag.putByte("PaintingWidth", (byte) 3);
		tag.putByte("PaintingHeight", (byte) 2);
		tag.putByte("FitMode", (byte) FitMode.COVER.ordinal());
		tag.putString("Title", "Evening Forest");
		tag.putUUID("AuthorUuid", author);
		tag.putString("AuthorName", "smokedev1");

		PaintingNbtSanitizer.ValidatedNbt parsed = PaintingNbtSanitizer.validateAndSanitize(tag);
		assertFalse(parsed.hadCorruption());
		assertEquals(Direction.EAST, parsed.facing());
		assertEquals(VALID_HASH, parsed.data().hash());
		assertEquals(3, parsed.data().widthBlocks());
		assertEquals(2, parsed.data().heightBlocks());
		assertEquals(FitMode.COVER, parsed.data().fitMode());
		assertEquals("Evening Forest", parsed.data().title());
		assertEquals(author, parsed.data().authorUuid());
		assertEquals("smokedev1", parsed.data().authorName());
	}

	@Test
	void corruptedEntityNbtDoesNotCrashChunk() {
		CompoundTag corrupt = new CompoundTag();
		corrupt.putByte("facing", (byte) 99);
		corrupt.putString("PaintingHash", "../../server.properties");
		corrupt.putByte("PaintingWidth", (byte) 127);
		corrupt.putByte("PaintingHeight", (byte) -5);
		corrupt.putByte("FitMode", (byte) 42);
		corrupt.putString("Title", "A".repeat(500) + "\u0000\u00A7cBad");
		corrupt.putString("AuthorUuid", "not-a-uuid-array");
		corrupt.putString("AuthorName", "\r\nEvil\tUser");

		PaintingNbtSanitizer.ValidatedNbt parsed = assertDoesNotThrow(
				() -> PaintingNbtSanitizer.validateAndSanitize(corrupt)
		);
		assertTrue(parsed.hadCorruption());
		assertEquals(Direction.NORTH, parsed.facing());
		assertEquals("", parsed.data().hash());
		assertEquals(1, parsed.data().widthBlocks());
		assertEquals(1, parsed.data().heightBlocks());
		assertEquals(FitMode.CONTAIN, parsed.data().fitMode());
		assertTrue(parsed.data().title().length() <= PaintingData.MAX_TITLE_LENGTH);
		assertFalse(parsed.data().title().contains("\u00A7"));
		assertEquals(PaintingData.UNKNOWN_AUTHOR, parsed.data().authorUuid());
	}

	@Test
	void emptyNbtFallsBackSafely() {
		PaintingNbtSanitizer.ValidatedNbt parsed = PaintingNbtSanitizer.validateAndSanitize(new CompoundTag());
		assertTrue(parsed.hadCorruption());
		assertEquals(Direction.NORTH, parsed.facing());
		assertEquals(1, parsed.data().widthBlocks());
		assertEquals(1, parsed.data().heightBlocks());
		assertEquals(FitMode.CONTAIN, parsed.data().fitMode());
		assertEquals("", parsed.data().hash());
	}
}
