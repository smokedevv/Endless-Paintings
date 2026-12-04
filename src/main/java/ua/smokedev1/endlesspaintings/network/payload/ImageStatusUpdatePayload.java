package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

public record ImageStatusUpdatePayload(String hash, byte status) implements CustomPacketPayload {
	public static final byte STATUS_BANNED = 0;
	public static final byte STATUS_AVAILABLE = 1;

	public static final Type<ImageStatusUpdatePayload> TYPE = new Type<>(EndlessPaintingsMod.id("image_status_update"));

	public static final StreamCodec<ByteBuf, ImageStatusUpdatePayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64), ImageStatusUpdatePayload::hash,
			ByteBufCodecs.BYTE, ImageStatusUpdatePayload::status,
			ImageStatusUpdatePayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
