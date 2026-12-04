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
		String title
) implements CustomPacketPayload {
	public static final int MAX_TOKEN_LENGTH = 64;
	public static final Type<ApplyPaintingPayload> TYPE = new Type<>(EndlessPaintingsMod.id("apply_painting"));

	public static final StreamCodec<ByteBuf, ApplyPaintingPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, ApplyPaintingPayload::containerId,
			ByteBufCodecs.stringUtf8(MAX_TOKEN_LENGTH), ApplyPaintingPayload::token,
			ByteBufCodecs.BYTE, ApplyPaintingPayload::sizeIndex,
			ByteBufCodecs.BYTE, ApplyPaintingPayload::fitModeIndex,
			ByteBufCodecs.stringUtf8(PaintingData.MAX_TITLE_LENGTH), ApplyPaintingPayload::title,
			ApplyPaintingPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
