package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

public record ImageMissingPayload(String hash, byte reason) implements CustomPacketPayload {
	public static final byte REASON_NOT_FOUND = 0;
	public static final byte REASON_BANNED = 1;
	public static final byte REASON_RATE_LIMITED = 2;

	public static final Type<ImageMissingPayload> TYPE = new Type<>(EndlessPaintingsMod.id("image_missing"));

	public static final StreamCodec<ByteBuf, ImageMissingPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64), ImageMissingPayload::hash,
			ByteBufCodecs.BYTE, ImageMissingPayload::reason,
			ImageMissingPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
