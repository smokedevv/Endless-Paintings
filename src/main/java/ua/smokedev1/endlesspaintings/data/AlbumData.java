package ua.smokedev1.endlesspaintings.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Data component for the openable, signable Artist's Album (holds up to 16 paintings).
 */
public record AlbumData(
		String title,
		UUID authorUuid,
		String authorName,
		boolean signed,
		List<PaintingData> paintings
) {
	public static final int MAX_PAINTINGS = 16;
	public static final int MAX_TITLE_LEN = 48;

	public AlbumData {
		title = PaintingData.sanitizeText(title, MAX_TITLE_LEN);
		authorUuid = authorUuid != null ? authorUuid : PaintingData.UNKNOWN_AUTHOR;
		authorName = PaintingData.sanitizeText(authorName, PaintingData.MAX_AUTHOR_LENGTH);
		List<PaintingData> safe = new ArrayList<>();
		if (paintings != null) {
			for (PaintingData p : paintings) {
				if (p != null && p.hasValidHash() && safe.size() < MAX_PAINTINGS) {
					safe.add(p);
				}
			}
		}
		paintings = Collections.unmodifiableList(safe);
	}

	public static final Codec<AlbumData> CODEC = RecordCodecBuilder.create(inst -> inst.group(
			Codec.STRING.optionalFieldOf("title", "").forGetter(AlbumData::title),
			UUIDUtil.CODEC.optionalFieldOf("author_uuid", PaintingData.UNKNOWN_AUTHOR).forGetter(AlbumData::authorUuid),
			Codec.STRING.optionalFieldOf("author_name", "").forGetter(AlbumData::authorName),
			Codec.BOOL.optionalFieldOf("signed", false).forGetter(AlbumData::signed),
			PaintingData.CODEC.listOf(0, MAX_PAINTINGS).optionalFieldOf("paintings", List.of()).forGetter(AlbumData::paintings)
	).apply(inst, AlbumData::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, AlbumData> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public AlbumData decode(RegistryFriendlyByteBuf buf) {
			String t = ByteBufCodecs.stringUtf8(MAX_TITLE_LEN).decode(buf);
			UUID uuid = UUIDUtil.STREAM_CODEC.decode(buf);
			String author = ByteBufCodecs.stringUtf8(PaintingData.MAX_AUTHOR_LENGTH).decode(buf);
			boolean isSigned = ByteBufCodecs.BOOL.decode(buf);
			int rawCount = ByteBufCodecs.VAR_INT.decode(buf);
			if (rawCount < 0 || rawCount > MAX_PAINTINGS) {
				throw new io.netty.handler.codec.DecoderException("Invalid AlbumData painting count: " + rawCount);
			}
			List<PaintingData> list = new ArrayList<>(rawCount);
			for (int i = 0; i < rawCount; i++) {
				list.add(PaintingData.STREAM_CODEC.decode(buf));
			}
			return new AlbumData(t, uuid, author, isSigned, list);
		}

		@Override
		public void encode(RegistryFriendlyByteBuf buf, AlbumData data) {
			ByteBufCodecs.stringUtf8(MAX_TITLE_LEN).encode(buf, data.title());
			UUIDUtil.STREAM_CODEC.encode(buf, data.authorUuid());
			ByteBufCodecs.stringUtf8(PaintingData.MAX_AUTHOR_LENGTH).encode(buf, data.authorName());
			ByteBufCodecs.BOOL.encode(buf, data.signed());
			ByteBufCodecs.VAR_INT.encode(buf, data.paintings().size());
			for (PaintingData p : data.paintings()) {
				PaintingData.STREAM_CODEC.encode(buf, p);
			}
		}
	};

	public static AlbumData empty() {
		return new AlbumData("", PaintingData.UNKNOWN_AUTHOR, "", false, List.of());
	}

	public boolean canAdd() {
		return !signed && paintings.size() < MAX_PAINTINGS;
	}

	public AlbumData withAdded(PaintingData p) {
		if (!canAdd() || p == null || !p.hasValidHash()) return this;
		List<PaintingData> next = new ArrayList<>(paintings);
		next.add(p);
		return new AlbumData(title, authorUuid, authorName, false, next);
	}

	public AlbumData withRemoved(int index) {
		if (signed || index < 0 || index >= paintings.size()) return this;
		List<PaintingData> next = new ArrayList<>(paintings);
		next.remove(index);
		return new AlbumData(title, authorUuid, authorName, false, next);
	}

	public AlbumData withSigned(String newTitle, UUID signerUuid, String signerName) {
		if (signed) return this;
		String clean = PaintingData.sanitizeText(newTitle, MAX_TITLE_LEN);
		if (clean.isEmpty()) clean = "Gallery Album";
		return new AlbumData(clean, signerUuid, signerName, true, paintings);
	}
}
