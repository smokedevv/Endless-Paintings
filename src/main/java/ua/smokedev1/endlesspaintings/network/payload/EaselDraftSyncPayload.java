package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

/**
 * S2C: Sent ONLY to players authorized to view this Easel's WIP draft sketch.
 * Empty draftPngBytes clears the client's cached draft for that Easel (e.g. when access is revoked).
 */
public record EaselDraftSyncPayload(BlockPos easelPos, byte sizeIndex, byte[] draftPngBytes) implements CustomPacketPayload {
	public static final Type<EaselDraftSyncPayload> TYPE = new Type<>(EndlessPaintingsMod.id("easel_draft_sync"));

	public static final StreamCodec<ByteBuf, EaselDraftSyncPayload> STREAM_CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, EaselDraftSyncPayload::easelPos,
			ByteBufCodecs.BYTE, EaselDraftSyncPayload::sizeIndex,
			ByteBufCodecs.byteArray(65_536), EaselDraftSyncPayload::draftPngBytes,
			EaselDraftSyncPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
