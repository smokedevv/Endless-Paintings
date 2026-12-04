package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaintingData;

public record ApplyPaintingPayload(
		int containerId,
		String token,
		byte sizeIndex,
		byte fitModeIndex,
		String title,
		float cropU0,
		float cropV0,
		float cropU1,
		float cropV1
) implements CustomPacketPayload {
	public static final int MAX_TOKEN_LENGTH = 64;
	public static final Type<ApplyPaintingPayload> TYPE = new Type<>(EndlessPaintingsMod.id("apply_painting"));

	public ApplyPaintingPayload(int containerId, String token, byte sizeIndex, byte fitModeIndex, String title) {
		this(containerId, token, sizeIndex, fitModeIndex, title, 0.0F, 0.0F, 1.0F, 1.0F);
	}

	public static final StreamCodec<ByteBuf, ApplyPaintingPayload> STREAM_CODEC = new StreamCodec<>() {
		@Override
		public ApplyPaintingPayload decode(ByteBuf buf) {
			int containerId = ByteBufCodecs.VAR_INT.decode(buf);
			String token = ByteBufCodecs.stringUtf8(MAX_TOKEN_LENGTH).decode(buf);
			byte sizeIndex = ByteBufCodecs.BYTE.decode(buf);
			byte fitModeIndex = ByteBufCodecs.BYTE.decode(buf);
			String title = ByteBufCodecs.stringUtf8(PaintingData.MAX_TITLE_LENGTH).decode(buf);
			float u0 = ByteBufCodecs.FLOAT.decode(buf);
			float v0 = ByteBufCodecs.FLOAT.decode(buf);
			float u1 = ByteBufCodecs.FLOAT.decode(buf);
			float v1 = ByteBufCodecs.FLOAT.decode(buf);
			return new ApplyPaintingPayload(containerId, token, sizeIndex, fitModeIndex, title, u0, v0, u1, v1);
		}

		@Override
		public void encode(ByteBuf buf, ApplyPaintingPayload p) {
			ByteBufCodecs.VAR_INT.encode(buf, p.containerId());
			ByteBufCodecs.stringUtf8(MAX_TOKEN_LENGTH).encode(buf, p.token());
			ByteBufCodecs.BYTE.encode(buf, p.sizeIndex());
			ByteBufCodecs.BYTE.encode(buf, p.fitModeIndex());
			ByteBufCodecs.stringUtf8(PaintingData.MAX_TITLE_LENGTH).encode(buf, p.title());
			ByteBufCodecs.FLOAT.encode(buf, p.cropU0());
			ByteBufCodecs.FLOAT.encode(buf, p.cropV0());
			ByteBufCodecs.FLOAT.encode(buf, p.cropU1());
			ByteBufCodecs.FLOAT.encode(buf, p.cropV1());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
