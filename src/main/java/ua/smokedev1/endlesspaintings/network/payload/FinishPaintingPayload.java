package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.FrameStyle;
import ua.smokedev1.endlesspaintings.data.PaintingData;

/**
 * C2S: Submits the hand-painted canvas PNG from the Paint Studio to create a finished CustomPaintingItem.
 * {@code frameStyleId} is ignored by the server: the finished painting keeps the frame already on the input canvas.
 * {@code allowedFrameStyles} is enforced when a frame is installed on or swapped onto a painting, not here.
 */
public record FinishPaintingPayload(
		int containerId,
		byte sizeIndex,
		String title,
		String frameStyleId,
		byte[] pngBytes
) implements CustomPacketPayload {
	public static final int MAX_PNG_BYTES = SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES;
	public static final Type<FinishPaintingPayload> TYPE = new Type<>(EndlessPaintingsMod.id("finish_painting"));

	public FinishPaintingPayload(int containerId, byte sizeIndex, String title, byte[] pngBytes) {
		this(containerId, sizeIndex, title, FrameStyle.DEFAULT.getSerializedName(), pngBytes);
	}

	public static final StreamCodec<ByteBuf, FinishPaintingPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, FinishPaintingPayload::containerId,
			ByteBufCodecs.BYTE, FinishPaintingPayload::sizeIndex,
			ByteBufCodecs.stringUtf8(PaintingData.MAX_TITLE_LENGTH), FinishPaintingPayload::title,
			ByteBufCodecs.stringUtf8(FrameStyle.MAX_ID_LENGTH), FinishPaintingPayload::frameStyleId,
			ByteBufCodecs.byteArray(MAX_PNG_BYTES), FinishPaintingPayload::pngBytes,
			FinishPaintingPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
