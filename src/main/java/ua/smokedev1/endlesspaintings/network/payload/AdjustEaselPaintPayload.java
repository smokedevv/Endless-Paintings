package ua.smokedev1.endlesspaintings.network.payload;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

/**
 * C2S payload sent when a survival player spends paint pixels (negative delta)
 * or undoes a stroke (positive refund delta) on an Artist's Easel.
 */
public record AdjustEaselPaintPayload(BlockPos easelPos, int delta) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<AdjustEaselPaintPayload> TYPE =
			new CustomPacketPayload.Type<>(EndlessPaintingsMod.id("adjust_easel_paint"));

	public static final StreamCodec<RegistryFriendlyByteBuf, AdjustEaselPaintPayload> STREAM_CODEC =
			StreamCodec.composite(
					BlockPos.STREAM_CODEC, AdjustEaselPaintPayload::easelPos,
					ByteBufCodecs.VAR_INT, AdjustEaselPaintPayload::delta,
					AdjustEaselPaintPayload::new
			);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
