package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.AlbumData;

/**
 * C2S: Server-authoritative actions on the held Artist's Album (Sign/Seal or Extract painting).
 */
public record AlbumActionPayload(
		byte handOrdinal,
		byte action,
		int index,
		String title
) implements CustomPacketPayload {
	public static final byte ACTION_SIGN = 1;
	public static final byte ACTION_EXTRACT = 2;

	public static final Type<AlbumActionPayload> TYPE = new Type<>(EndlessPaintingsMod.id("album_action"));

	public static final StreamCodec<ByteBuf, AlbumActionPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.BYTE, AlbumActionPayload::handOrdinal,
			ByteBufCodecs.BYTE, AlbumActionPayload::action,
			ByteBufCodecs.VAR_INT, AlbumActionPayload::index,
			ByteBufCodecs.stringUtf8(AlbumData.MAX_TITLE_LEN), AlbumActionPayload::title,
			AlbumActionPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
