package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

public record ImageChunkPayload(
		String hash,
		int chunkIndex,
		int totalChunks,
		int totalBytes,
		byte[] data
) implements CustomPacketPayload {
	public static final int MAX_CHUNK_BYTES = 24_576; // 24 KiB (well below 1 MiB S2C and 32 KiB C2S limits)
	public static final Type<ImageChunkPayload> TYPE = new Type<>(EndlessPaintingsMod.id("image_chunk"));

	public static final StreamCodec<ByteBuf, ImageChunkPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64), ImageChunkPayload::hash,
			ByteBufCodecs.VAR_INT, ImageChunkPayload::chunkIndex,
			ByteBufCodecs.VAR_INT, ImageChunkPayload::totalChunks,
			ByteBufCodecs.VAR_INT, ImageChunkPayload::totalBytes,
			ByteBufCodecs.byteArray(MAX_CHUNK_BYTES), ImageChunkPayload::data,
			ImageChunkPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
