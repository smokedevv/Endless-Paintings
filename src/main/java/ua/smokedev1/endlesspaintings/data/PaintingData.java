package ua.smokedev1.endlesspaintings.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;

public record PaintingData(
		String hash,
		int widthBlocks,
		int heightBlocks,
		FitMode fitMode,
		String title,
		UUID authorUuid,
		String authorName,
		float cropU0,
		float cropV0,
		float cropU1,
		float cropV1,
		FrameStyle frameStyle,
		long createdAtEpochSec,
		boolean copy,
		int pixelWidth,
		int pixelHeight,
		int paintedPixels
) {
	public static final int MAX_TITLE_LENGTH = 64;
	public static final int MAX_AUTHOR_LENGTH = 32;
	public static final float MIN_CROP_SPAN = 0.05F;
	public static final int MIN_CUSTOM_PIXELS = 1;
	public static final int MAX_CUSTOM_PIXELS = 128;
	public static final int UNKNOWN_PAINTED_PIXELS = -1;
	public static final UUID UNKNOWN_AUTHOR = new UUID(0L, 0L);

	public PaintingData(String hash, int widthBlocks, int heightBlocks, FitMode fitMode, String title, UUID authorUuid, String authorName) {
		this(hash, widthBlocks, heightBlocks, fitMode, title, authorUuid, authorName, 0.0F, 0.0F, 1.0F, 1.0F, FrameStyle.OAK, 0L, false, 0, 0, UNKNOWN_PAINTED_PIXELS);
	}

	public PaintingData(String hash, int widthBlocks, int heightBlocks, FitMode fitMode, String title, UUID authorUuid, String authorName,
						float cropU0, float cropV0, float cropU1, float cropV1) {
		this(hash, widthBlocks, heightBlocks, fitMode, title, authorUuid, authorName, cropU0, cropV0, cropU1, cropV1, FrameStyle.OAK, 0L, false, 0, 0, UNKNOWN_PAINTED_PIXELS);
	}

	public PaintingData(String hash, int widthBlocks, int heightBlocks, FitMode fitMode, String title, UUID authorUuid, String authorName,
						float cropU0, float cropV0, float cropU1, float cropV1, FrameStyle frameStyle) {
		this(hash, widthBlocks, heightBlocks, fitMode, title, authorUuid, authorName, cropU0, cropV0, cropU1, cropV1, frameStyle, 0L, false, 0, 0, UNKNOWN_PAINTED_PIXELS);
	}

	public PaintingData(String hash, int widthBlocks, int heightBlocks, FitMode fitMode, String title, UUID authorUuid, String authorName,
						float cropU0, float cropV0, float cropU1, float cropV1, FrameStyle frameStyle, long createdAtEpochSec, boolean copy) {
		this(hash, widthBlocks, heightBlocks, fitMode, title, authorUuid, authorName, cropU0, cropV0, cropU1, cropV1, frameStyle, createdAtEpochSec, copy, 0, 0, UNKNOWN_PAINTED_PIXELS);
	}

	private record PixelMeta(int pixelWidth, int pixelHeight, int paintedPixels) {
		static final MapCodec<PixelMeta> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
				Codec.INT.optionalFieldOf("pixel_width", 0).forGetter(PixelMeta::pixelWidth),
				Codec.INT.optionalFieldOf("pixel_height", 0).forGetter(PixelMeta::pixelHeight),
				Codec.INT.optionalFieldOf("painted_pixels", UNKNOWN_PAINTED_PIXELS).forGetter(PixelMeta::paintedPixels)
		).apply(i, PixelMeta::new));
	}

	public static final Codec<PaintingData> CODEC = RecordCodecBuilder.<PaintingData>create(instance -> instance.group(
			Codec.STRING.fieldOf("hash").forGetter(PaintingData::hash),
			Codec.INT.fieldOf("width").forGetter(PaintingData::widthBlocks),
			Codec.INT.fieldOf("height").forGetter(PaintingData::heightBlocks),
			FitMode.CODEC.optionalFieldOf("fit_mode", FitMode.CONTAIN).forGetter(PaintingData::fitMode),
			Codec.STRING.optionalFieldOf("title", "").forGetter(PaintingData::title),
			UUIDUtil.CODEC.optionalFieldOf("author_uuid", UNKNOWN_AUTHOR).forGetter(PaintingData::authorUuid),
			Codec.STRING.optionalFieldOf("author_name", "").forGetter(PaintingData::authorName),
			Codec.FLOAT.optionalFieldOf("crop_u0", 0.0F).forGetter(PaintingData::cropU0),
			Codec.FLOAT.optionalFieldOf("crop_v0", 0.0F).forGetter(PaintingData::cropV0),
			Codec.FLOAT.optionalFieldOf("crop_u1", 1.0F).forGetter(PaintingData::cropU1),
			Codec.FLOAT.optionalFieldOf("crop_v1", 1.0F).forGetter(PaintingData::cropV1),
			FrameStyle.CODEC.optionalFieldOf("frame", FrameStyle.OAK).forGetter(PaintingData::frameStyle),
			Codec.LONG.optionalFieldOf("created_at", 0L).forGetter(PaintingData::createdAtEpochSec),
			Codec.BOOL.optionalFieldOf("copy", false).forGetter(PaintingData::copy),
			PixelMeta.MAP_CODEC.forGetter(d -> new PixelMeta(d.pixelWidth(), d.pixelHeight(), d.paintedPixels()))
	).apply(instance, (hash, w, h, mode, title, uuid, author, u0, v0, u1, v1, frame, createdAt, isCopy, meta) ->
			sanitized(hash, w, h, mode, title, uuid, author, u0, v0, u1, v1, frame, createdAt, isCopy,
					meta.pixelWidth(), meta.pixelHeight(), meta.paintedPixels()))).validate(PaintingData::validateCodec);

	public static final StreamCodec<RegistryFriendlyByteBuf, PaintingData> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public PaintingData decode(RegistryFriendlyByteBuf buf) {
			String hash = ByteBufCodecs.stringUtf8(64).decode(buf);
			int w = ByteBufCodecs.VAR_INT.decode(buf);
			int h = ByteBufCodecs.VAR_INT.decode(buf);
			FitMode mode = FitMode.STREAM_CODEC.decode(buf);
			String title = ByteBufCodecs.stringUtf8(MAX_TITLE_LENGTH).decode(buf);
			UUID authorUuid = UUIDUtil.STREAM_CODEC.decode(buf);
			String authorName = ByteBufCodecs.stringUtf8(MAX_AUTHOR_LENGTH).decode(buf);
			float u0 = ByteBufCodecs.FLOAT.decode(buf);
			float v0 = ByteBufCodecs.FLOAT.decode(buf);
			float u1 = ByteBufCodecs.FLOAT.decode(buf);
			float v1 = ByteBufCodecs.FLOAT.decode(buf);
			FrameStyle frame = FrameStyle.STREAM_CODEC.decode(buf);
			long createdAt = ByteBufCodecs.VAR_LONG.decode(buf);
			boolean isCopy = ByteBufCodecs.BOOL.decode(buf);
			int pxW = ByteBufCodecs.VAR_INT.decode(buf);
			int pxH = ByteBufCodecs.VAR_INT.decode(buf);
			int paintedPx = ByteBufCodecs.VAR_INT.decode(buf);
			return sanitized(hash, w, h, mode, title, authorUuid, authorName, u0, v0, u1, v1, frame, createdAt, isCopy, pxW, pxH, paintedPx);
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, PaintingData data) {
			ByteBufCodecs.stringUtf8(64).encode(buf, data.hash());
			ByteBufCodecs.VAR_INT.encode(buf, data.widthBlocks());
			ByteBufCodecs.VAR_INT.encode(buf, data.heightBlocks());
			FitMode.STREAM_CODEC.encode(buf, data.fitMode());
			ByteBufCodecs.stringUtf8(MAX_TITLE_LENGTH).encode(buf, data.title());
			UUIDUtil.STREAM_CODEC.encode(buf, data.authorUuid());
			ByteBufCodecs.stringUtf8(MAX_AUTHOR_LENGTH).encode(buf, data.authorName());
			ByteBufCodecs.FLOAT.encode(buf, data.cropU0());
			ByteBufCodecs.FLOAT.encode(buf, data.cropV0());
			ByteBufCodecs.FLOAT.encode(buf, data.cropU1());
			ByteBufCodecs.FLOAT.encode(buf, data.cropV1());
			FrameStyle.STREAM_CODEC.encode(buf, data.frameStyle());
			ByteBufCodecs.VAR_LONG.encode(buf, data.createdAtEpochSec());
			ByteBufCodecs.BOOL.encode(buf, data.copy());
			ByteBufCodecs.VAR_INT.encode(buf, data.pixelWidth());
			ByteBufCodecs.VAR_INT.encode(buf, data.pixelHeight());
			ByteBufCodecs.VAR_INT.encode(buf, data.paintedPixels());
		}
	};

	public static PaintingData empty() {
		return new PaintingData("", 1, 1, FitMode.CONTAIN, "", UNKNOWN_AUTHOR, "", 0.0F, 0.0F, 1.0F, 1.0F, FrameStyle.FRAMELESS, 0L, false, 0, 0, UNKNOWN_PAINTED_PIXELS);
	}

	public static PaintingData sanitized(String hash, int width, int height, FitMode fitMode, String title, UUID authorUuid, String authorName) {
		return sanitized(hash, width, height, fitMode, title, authorUuid, authorName, 0.0F, 0.0F, 1.0F, 1.0F, FrameStyle.OAK, 0L, false, 0, 0, UNKNOWN_PAINTED_PIXELS);
	}

	public static PaintingData sanitized(String hash, int width, int height, FitMode fitMode, String title, UUID authorUuid, String authorName,
										 float u0, float v0, float u1, float v1, FrameStyle frameStyle) {
		return sanitized(hash, width, height, fitMode, title, authorUuid, authorName, u0, v0, u1, v1, frameStyle, 0L, false, 0, 0, UNKNOWN_PAINTED_PIXELS);
	}

	public static PaintingData sanitized(String hash, int width, int height, FitMode fitMode, String title, UUID authorUuid, String authorName,
										 float u0, float v0, float u1, float v1, FrameStyle frameStyle, long createdAtEpochSec, boolean copy) {
		return sanitized(hash, width, height, fitMode, title, authorUuid, authorName, u0, v0, u1, v1, frameStyle, createdAtEpochSec, copy, 0, 0, UNKNOWN_PAINTED_PIXELS);
	}

	public static PaintingData sanitized(String hash, int width, int height, FitMode fitMode, String title, UUID authorUuid, String authorName,
										 float u0, float v0, float u1, float v1, FrameStyle frameStyle, long createdAtEpochSec, boolean copy,
										 int pixelWidth, int pixelHeight, int paintedPixels) {
		String safeHash = isValidHash(hash) ? hash : "";
		PaintingSize size = PaintingSize.fromDimensions(width, height).orElse(PaintingSize.S1X1);
		FitMode safeMode = fitMode != null ? fitMode : FitMode.CONTAIN;
		String safeTitle = sanitizeText(title, MAX_TITLE_LENGTH);
		UUID safeUuid = authorUuid != null ? authorUuid : UNKNOWN_AUTHOR;
		String safeAuthor = sanitizeText(authorName, MAX_AUTHOR_LENGTH);
		float[] crop = sanitizeCrop(u0, v0, u1, v1);
		FrameStyle safeFrame = frameStyle != null ? frameStyle : FrameStyle.OAK;
		long safeTime = Math.min(Math.max(0L, createdAtEpochSec), 253_402_300_799L);
		int safePxW = (pixelWidth >= MIN_CUSTOM_PIXELS && pixelWidth <= MAX_CUSTOM_PIXELS) ? pixelWidth : 0;
		int safePxH = (pixelHeight >= MIN_CUSTOM_PIXELS && pixelHeight <= MAX_CUSTOM_PIXELS) ? pixelHeight : 0;
		int maxPossiblePx = MAX_CUSTOM_PIXELS * MAX_CUSTOM_PIXELS;
		int safePainted = paintedPixels < 0 ? UNKNOWN_PAINTED_PIXELS : Math.min(paintedPixels, maxPossiblePx);
		return new PaintingData(safeHash, size.width(), size.height(), safeMode, safeTitle, safeUuid, safeAuthor,
				crop[0], crop[1], crop[2], crop[3], safeFrame, safeTime, copy, safePxW, safePxH, safePainted);
	}

	public int effectivePixelWidth() {
		return pixelWidth > 0 ? pixelWidth : widthBlocks * 32;
	}

	public int effectivePixelHeight() {
		return pixelHeight > 0 ? pixelHeight : heightBlocks * 32;
	}

	public PaintingData asCopy() {
		return new PaintingData(hash, widthBlocks, heightBlocks, fitMode, title, authorUuid, authorName,
				cropU0, cropV0, cropU1, cropV1, FrameStyle.FRAMELESS, createdAtEpochSec, true, pixelWidth, pixelHeight, paintedPixels);
	}

	public PaintingData withHash(String nextHash) {
		return new PaintingData(nextHash != null ? nextHash : "", widthBlocks, heightBlocks, fitMode, title, authorUuid, authorName,
				cropU0, cropV0, cropU1, cropV1, frameStyle, createdAtEpochSec, copy, pixelWidth, pixelHeight, paintedPixels);
	}

	public PaintingData withPaintedPixels(int nextPaintedPixels) {
		return new PaintingData(hash, widthBlocks, heightBlocks, fitMode, title, authorUuid, authorName,
				cropU0, cropV0, cropU1, cropV1, frameStyle, createdAtEpochSec, copy, pixelWidth, pixelHeight, Math.max(0, nextPaintedPixels));
	}

	public PaintingData withFrame(FrameStyle nextFrame) {
		return new PaintingData(hash, widthBlocks, heightBlocks, fitMode, title, authorUuid, authorName,
				cropU0, cropV0, cropU1, cropV1, nextFrame != null ? nextFrame : FrameStyle.OAK, createdAtEpochSec, copy, pixelWidth, pixelHeight, paintedPixels);
	}

	public static float[] sanitizeCrop(float u0, float v0, float u1, float v1) {
		if (!Float.isFinite(u0) || !Float.isFinite(v0) || !Float.isFinite(u1) || !Float.isFinite(v1)) {
			return new float[]{0.0F, 0.0F, 1.0F, 1.0F};
		}
		float su0 = Math.max(0.0F, Math.min(1.0F - MIN_CROP_SPAN, u0));
		float sv0 = Math.max(0.0F, Math.min(1.0F - MIN_CROP_SPAN, v0));
		float su1 = Math.max(su0 + MIN_CROP_SPAN, Math.min(1.0F, u1));
		float sv1 = Math.max(sv0 + MIN_CROP_SPAN, Math.min(1.0F, v1));
		return new float[]{su0, sv0, su1, sv1};
	}

	private static DataResult<PaintingData> validateCodec(PaintingData data) {
		if (!data.hash().isEmpty() && !isValidHash(data.hash())) {
			return DataResult.error(() -> "Invalid painting SHA-256 hash");
		}
		if (PaintingSize.fromDimensions(data.widthBlocks(), data.heightBlocks()).isEmpty()) {
			return DataResult.error(() -> "Invalid painting dimensions: " + data.widthBlocks() + "x" + data.heightBlocks());
		}
		return DataResult.success(data);
	}

	public static boolean isValidHash(String value) {
		if (value == null || value.length() != 64) {
			return false;
		}
		for (int i = 0; i < 64; i++) {
			char c = value.charAt(i);
			boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
			if (!hex) {
				return false;
			}
		}
		return true;
	}

	public static String sanitizeText(String raw, int maxLen) {
		if (raw == null || raw.isEmpty()) {
			return "";
		}
		StringBuilder sb = new StringBuilder(Math.min(raw.length(), maxLen));
		for (int i = 0; i < raw.length() && sb.length() < maxLen; i++) {
			char c = raw.charAt(i);
			if (c >= 0x20 && c != 0x7F && c != '\u00A7') {
				sb.append(c);
			}
		}
		return sb.toString().trim();
	}

	public boolean hasValidHash() {
		return isValidHash(hash);
	}
}
