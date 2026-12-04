package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder;

public record PreviewResultPayload(
		int seq,
		byte status,
		String errorKey,
		String token,
		int origWidth,
		int origHeight,
		byte[] thumbnailPng
) implements CustomPacketPayload {
	public static final byte STATUS_OK = 0;
	public static final byte STATUS_ERROR = 1;
	public static final Type<PreviewResultPayload> TYPE = new Type<>(EndlessPaintingsMod.id("preview_result"));

	public static final StreamCodec<ByteBuf, PreviewResultPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public PreviewResultPayload decode(ByteBuf buf) {
			int seq = ByteBufCodecs.VAR_INT.decode(buf);
			byte status = ByteBufCodecs.BYTE.decode(buf);
			String errorKey = ByteBufCodecs.stringUtf8(64).decode(buf);
			String token = ByteBufCodecs.stringUtf8(64).decode(buf);
			int origW = ByteBufCodecs.VAR_INT.decode(buf);
			int origH = ByteBufCodecs.VAR_INT.decode(buf);
			byte[] thumb = ByteBufCodecs.byteArray(ImageValidatorAndEncoder.THUMBNAIL_MAX_BYTES).decode(buf);
			return new PreviewResultPayload(seq, status, errorKey, token, origW, origH, thumb);
		}

		@Override
		public void encode(ByteBuf buf, PreviewResultPayload p) {
			ByteBufCodecs.VAR_INT.encode(buf, p.seq());
			ByteBufCodecs.BYTE.encode(buf, p.status());
			ByteBufCodecs.stringUtf8(64).encode(buf, p.errorKey());
			ByteBufCodecs.stringUtf8(64).encode(buf, p.token());
			ByteBufCodecs.VAR_INT.encode(buf, p.origWidth());
			ByteBufCodecs.VAR_INT.encode(buf, p.origHeight());
			ByteBufCodecs.byteArray(ImageValidatorAndEncoder.THUMBNAIL_MAX_BYTES).encode(buf, p.thumbnailPng());
		}
	};

	public static PreviewResultPayload ok(int seq, String token, int origW, int origH, byte[] thumbnailPng) {
		return new PreviewResultPayload(seq, STATUS_OK, "", token, origW, origH, thumbnailPng);
	}

	public static PreviewResultPayload error(int seq, String errorKey) {
		return new PreviewResultPayload(seq, STATUS_ERROR, errorKey == null ? "error.invalid_url" : errorKey, "", 0, 0, new byte[0]);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
