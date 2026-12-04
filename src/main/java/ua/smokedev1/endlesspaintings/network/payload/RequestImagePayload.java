package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

public record RequestImagePayload(String hash) implements CustomPacketPayload {
	public static final Type<RequestImagePayload> TYPE = new Type<>(EndlessPaintingsMod.id("request_image"));

	public static final StreamCodec<ByteBuf, RequestImagePayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.stringUtf8(64), RequestImagePayload::hash,
			RequestImagePayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
