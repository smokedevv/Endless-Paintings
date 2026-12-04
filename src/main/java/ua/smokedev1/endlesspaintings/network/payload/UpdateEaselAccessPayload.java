package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

/**
 * C2S: Owner-only Easel privacy control (switch PRIVATE/TRUSTED/PUBLIC or add/remove up to 3 trusted players).
 */
public record UpdateEaselAccessPayload(
		int containerId,
		byte action,
		byte accessModeIndex,
		String targetName
) implements CustomPacketPayload {
	public static final byte ACTION_SET_MODE = 0;
	public static final byte ACTION_ADD_TRUSTED = 1;
	public static final byte ACTION_REMOVE_TRUSTED = 2;

	public static final Type<UpdateEaselAccessPayload> TYPE = new Type<>(EndlessPaintingsMod.id("update_easel_access"));

	public static final StreamCodec<ByteBuf, UpdateEaselAccessPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, UpdateEaselAccessPayload::containerId,
			ByteBufCodecs.BYTE, UpdateEaselAccessPayload::action,
			ByteBufCodecs.BYTE, UpdateEaselAccessPayload::accessModeIndex,
			ByteBufCodecs.stringUtf8(32), UpdateEaselAccessPayload::targetName,
			UpdateEaselAccessPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
