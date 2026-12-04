package ua.smokedev1.endlesspaintings.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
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
		String authorName
) {
	public static final int MAX_TITLE_LENGTH = 64;
	public static final int MAX_AUTHOR_LENGTH = 32;
	public static final UUID UNKNOWN_AUTHOR = new UUID(0L, 0L);

	public static final Codec<PaintingData> CODEC = RecordCodecBuilder.<PaintingData>create(instance -> instance.group(
			Codec.STRING.fieldOf("hash").forGetter(PaintingData::hash),
			Codec.INT.fieldOf("width").forGetter(PaintingData::widthBlocks),
			Codec.INT.fieldOf("height").forGetter(PaintingData::heightBlocks),
			FitMode.CODEC.optionalFieldOf("fit_mode", FitMode.CONTAIN).forGetter(PaintingData::fitMode),
			Codec.STRING.optionalFieldOf("title", "").forGetter(PaintingData::title),
			UUIDUtil.CODEC.optionalFieldOf("author_uuid", UNKNOWN_AUTHOR).forGetter(PaintingData::authorUuid),
			Codec.STRING.optionalFieldOf("author_name", "").forGetter(PaintingData::authorName)
	).apply(instance, PaintingData::sanitized)).validate(PaintingData::validateCodec);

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
			return sanitized(hash, w, h, mode, title, authorUuid, authorName);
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
		}
	};

	public static PaintingData empty() {
		return new PaintingData("", 1, 1, FitMode.CONTAIN, "", UNKNOWN_AUTHOR, "");
	}

	public static PaintingData sanitized(String hash, int width, int height, FitMode fitMode, String title, UUID authorUuid, String authorName) {
		String safeHash = isValidHash(hash) ? hash : "";
		PaintingSize size = PaintingSize.fromDimensions(width, height).orElse(PaintingSize.S1X1);
		FitMode safeMode = fitMode != null ? fitMode : FitMode.CONTAIN;
		String safeTitle = sanitizeText(title, MAX_TITLE_LENGTH);
		UUID safeUuid = authorUuid != null ? authorUuid : UNKNOWN_AUTHOR;
		String safeAuthor = sanitizeText(authorName, MAX_AUTHOR_LENGTH);
		return new PaintingData(safeHash, size.width(), size.height(), safeMode, safeTitle, safeUuid, safeAuthor);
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
