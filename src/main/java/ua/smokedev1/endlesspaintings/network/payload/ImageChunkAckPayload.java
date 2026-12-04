package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

public record ImageChunkAckPayload(String hash, int ackedChunkIndex) implements CustomPacketPayload {
	public static final Type<ImageChunkAckPayload> TYPE = new Type<>(EndlessPaintingsMod.id("image_chunk_ack"));

	public static final StreamCodec<ByteBuf, ImageChunkAckPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64), ImageChunkAckPayload::hash,
			ByteBufCodecs.VAR_INT, ImageChunkAckPayload::ackedChunkIndex,
			ImageChunkAckPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
