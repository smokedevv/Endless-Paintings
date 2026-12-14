package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaletteData;

/**
 * C2S: Writes the player's named custom palette from the Easel into an Artist's Palette item
 * in their inventory so it can be shared or traded with other players.
 */
public record SyncPaletteItemPayload(PaletteData palette) implements CustomPacketPayload {
	public static final Type<SyncPaletteItemPayload> TYPE = new Type<>(EndlessPaintingsMod.id("sync_palette_item"));

	public static final StreamCodec<ByteBuf, SyncPaletteItemPayload> STREAM_CODEC = StreamCodec.composite(
			PaletteData.STREAM_CODEC, SyncPaletteItemPayload::palette,
			SyncPaletteItemPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
