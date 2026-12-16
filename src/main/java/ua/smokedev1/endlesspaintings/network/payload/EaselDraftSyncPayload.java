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
 * artworkHash carries the hash of a finished painting on a non-public easel; the block entity's shared sync tag
 * omits it, so only authorized viewers learn it. Empty when there is none or the viewer is not authorized.
 */
public record EaselDraftSyncPayload(BlockPos easelPos, byte sizeIndex, byte[] draftPngBytes, String artworkHash) implements CustomPacketPayload {
	public static final Type<EaselDraftSyncPayload> TYPE = new Type<>(EndlessPaintingsMod.id("easel_draft_sync"));

	public static final StreamCodec<ByteBuf, EaselDraftSyncPayload> STREAM_CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, EaselDraftSyncPayload::easelPos,
			ByteBufCodecs.BYTE, EaselDraftSyncPayload::sizeIndex,
			ByteBufCodecs.byteArray(65_536), EaselDraftSyncPayload::draftPngBytes,
			ByteBufCodecs.stringUtf8(64), EaselDraftSyncPayload::artworkHash,
			EaselDraftSyncPayload::new
	);

	public EaselDraftSyncPayload(BlockPos easelPos, byte sizeIndex, byte[] draftPngBytes) {
		this(easelPos, sizeIndex, draftPngBytes, "");
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
