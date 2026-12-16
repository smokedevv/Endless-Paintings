package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

/**
 * C2S: asks for an easel's draft and private artwork hash when the client renders an easel it has no data for
 * (for example after walking into range). The server answers with {@link EaselDraftSyncPayload} only if the
 * player may see the easel's artwork.
 */
public record RequestEaselSyncPayload(BlockPos easelPos) implements CustomPacketPayload {
	public static final Type<RequestEaselSyncPayload> TYPE = new Type<>(EndlessPaintingsMod.id("request_easel_sync"));

	public static final StreamCodec<ByteBuf, RequestEaselSyncPayload> STREAM_CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, RequestEaselSyncPayload::easelPos,
			RequestEaselSyncPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
