package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

/**
 * C2S: Operator-only moderation action from AdminGalleryScreen (ban, unban, give copy, refresh).
 */
public record AdminPaintingActionPayload(byte action, String hash) implements CustomPacketPayload {
	public static final byte ACTION_BAN = 0;
	public static final byte ACTION_UNBAN = 1;
	public static final byte ACTION_GIVE_COPY = 2;
	public static final byte ACTION_REFRESH = 3;
	public static final byte ACTION_DELETE = 4;

	public static final Type<AdminPaintingActionPayload> TYPE = new Type<>(EndlessPaintingsMod.id("admin_painting_action"));

	public static final StreamCodec<ByteBuf, AdminPaintingActionPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.BYTE, AdminPaintingActionPayload::action,
			ByteBufCodecs.stringUtf8(64), AdminPaintingActionPayload::hash,
			AdminPaintingActionPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
