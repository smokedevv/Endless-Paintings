package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

/**
 * C2S: Saves the WIP painted sketch on the EaselBlockEntity (max 28 KiB, safely under 32 KiB C2S limit).
 */
public record SaveEaselDraftPayload(int containerId, byte sizeIndex, byte[] pngBytes) implements CustomPacketPayload {
	public static final int MAX_DRAFT_PNG_BYTES = 28_672; // 28 KiB (well below 32,767 B vanilla C2S cap)
	public static final Type<SaveEaselDraftPayload> TYPE = new Type<>(EndlessPaintingsMod.id("save_easel_draft"));

	public static final StreamCodec<ByteBuf, SaveEaselDraftPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, SaveEaselDraftPayload::containerId,
			ByteBufCodecs.BYTE, SaveEaselDraftPayload::sizeIndex,
			ByteBufCodecs.byteArray(MAX_DRAFT_PNG_BYTES), SaveEaselDraftPayload::pngBytes,
			SaveEaselDraftPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
