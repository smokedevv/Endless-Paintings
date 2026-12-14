package ua.smokedev1.endlesspaintings.entity;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.data.PaintingSize;

import java.util.UUID;

/**
 * Pure, side-effect-free NBT validator for CustomPaintingEntity (T-18).
 * Guarantees that corrupted NBT never throws or crashes chunk loading.
 */
public final class PaintingNbtSanitizer {
	private PaintingNbtSanitizer() {
	}

	public record ValidatedNbt(PaintingData data, Direction facing, boolean hadCorruption, String warnings) {
	}

	public static ValidatedNbt validateAndSanitize(CompoundTag tag) {
		StringBuilder warnings = new StringBuilder();

		Direction facing = Direction.NORTH;
		if (tag.contains("facing", CompoundTag.TAG_ANY_NUMERIC)) {
			int rawFacing = tag.getByte("facing");
			if (rawFacing >= 0 && rawFacing <= 3) {
				facing = Direction.from2DDataValue(rawFacing);
			} else {
				warnings.append("invalid facing=").append(rawFacing).append("; ");
			}
		} else {
			warnings.append("missing facing; ");
		}

		int rawW = tag.contains("PaintingWidth", CompoundTag.TAG_ANY_NUMERIC) ? tag.getByte("PaintingWidth") : 1;
		int rawH = tag.contains("PaintingHeight", CompoundTag.TAG_ANY_NUMERIC) ? tag.getByte("PaintingHeight") : 1;
		PaintingSize size = PaintingSize.fromDimensions(rawW, rawH).orElse(null);
		if (size == null) {
			warnings.append("invalid size=").append(rawW).append("x").append(rawH).append("; ");
			size = PaintingSize.S1X1;
		}

		int rawFit = tag.contains("FitMode", CompoundTag.TAG_ANY_NUMERIC) ? tag.getByte("FitMode") : 0;
		FitMode fitMode;
		if (rawFit >= 0 && rawFit < FitMode.values().length) {
			fitMode = FitMode.values()[rawFit];
		} else {
			warnings.append("invalid fitMode=").append(rawFit).append("; ");
			fitMode = FitMode.CONTAIN;
		}

		String rawHash = tag.getString("PaintingHash");
		String safeHash = "";
		if (!rawHash.isEmpty()) {
			if (PaintingData.isValidHash(rawHash)) {
				safeHash = rawHash;
			} else {
				warnings.append("invalid hash; ");
			}
		}

		String rawTitle = tag.getString("Title");
		String safeTitle = PaintingData.sanitizeText(rawTitle, PaintingData.MAX_TITLE_LENGTH);

		UUID authorUuid = PaintingData.UNKNOWN_AUTHOR;
		if (tag.hasUUID("AuthorUuid")) {
			try {
				authorUuid = tag.getUUID("AuthorUuid");
			} catch (IllegalArgumentException e) {
				warnings.append("corrupt AuthorUuid; ");
			}
		}

		String safeAuthor = PaintingData.sanitizeText(tag.getString("AuthorName"), PaintingData.MAX_AUTHOR_LENGTH);
		float u0 = tag.contains("CropU0", CompoundTag.TAG_ANY_NUMERIC) ? tag.getFloat("CropU0") : 0.0F;
		float v0 = tag.contains("CropV0", CompoundTag.TAG_ANY_NUMERIC) ? tag.getFloat("CropV0") : 0.0F;
		float u1 = tag.contains("CropU1", CompoundTag.TAG_ANY_NUMERIC) ? tag.getFloat("CropU1") : 1.0F;
		float v1 = tag.contains("CropV1", CompoundTag.TAG_ANY_NUMERIC) ? tag.getFloat("CropV1") : 1.0F;
		float[] crop = PaintingData.sanitizeCrop(u0, v0, u1, v1);
		ua.smokedev1.endlesspaintings.data.FrameStyle frameStyle = ua.smokedev1.endlesspaintings.data.FrameStyle.DEFAULT;
		if (tag.contains("FrameStyle", CompoundTag.TAG_STRING)) {
			String rawFrame = tag.getString("FrameStyle");
			var parsedFrame = ua.smokedev1.endlesspaintings.data.FrameStyle.tryByName(rawFrame);
			if (parsedFrame.isPresent()) {
				frameStyle = parsedFrame.get();
			} else if (!rawFrame.isEmpty()) {
				warnings.append("unknown FrameStyle=").append(rawFrame).append("; ");
			}
		} else if (tag.contains("FrameStyle")) {
			warnings.append("corrupt FrameStyle tag type; ");
		}
		long createdAt = tag.contains("CreatedAt", CompoundTag.TAG_ANY_NUMERIC) ? Math.max(0L, tag.getLong("CreatedAt")) : 0L;
		boolean isCopy = tag.getBoolean("IsCopy");
		int pixelW = tag.contains("PixelWidth", CompoundTag.TAG_ANY_NUMERIC) ? tag.getInt("PixelWidth") : 0;
		int pixelH = tag.contains("PixelHeight", CompoundTag.TAG_ANY_NUMERIC) ? tag.getInt("PixelHeight") : 0;
		int paintedPx = tag.contains("PaintedPixels", CompoundTag.TAG_ANY_NUMERIC) ? tag.getInt("PaintedPixels") : PaintingData.UNKNOWN_PAINTED_PIXELS;

		PaintingData data = PaintingData.sanitized(safeHash, size.width(), size.height(), fitMode, safeTitle, authorUuid, safeAuthor,
				crop[0], crop[1], crop[2], crop[3], frameStyle, createdAt, isCopy, pixelW, pixelH, paintedPx);
		return new ValidatedNbt(data, facing, warnings.length() > 0, warnings.toString());
	}
}
