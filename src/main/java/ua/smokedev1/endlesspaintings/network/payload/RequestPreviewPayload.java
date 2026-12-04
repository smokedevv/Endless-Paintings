package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.image.PinnedHttpsClient;

public record RequestPreviewPayload(int containerId, int seq, String url) implements CustomPacketPayload {
	public static final Type<RequestPreviewPayload> TYPE = new Type<>(EndlessPaintingsMod.id("request_preview"));

	public static final StreamCodec<ByteBuf, RequestPreviewPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, RequestPreviewPayload::containerId,
			ByteBufCodecs.VAR_INT, RequestPreviewPayload::seq,
			ByteBufCodecs.stringUtf8(PinnedHttpsClient.MAX_URL_LENGTH), RequestPreviewPayload::url,
			RequestPreviewPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
