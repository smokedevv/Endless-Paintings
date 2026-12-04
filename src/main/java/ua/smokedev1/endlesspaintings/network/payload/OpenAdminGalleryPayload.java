package ua.smokedev1.endlesspaintings.network.payload;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

import java.util.List;

/**
 * S2C: Sends the server's painting registry metadata to an operator to open/refresh AdminGalleryScreen.
 */
public record OpenAdminGalleryPayload(
		List<Entry> entries,
		long totalUsedBytes,
		long diskQuotaBytes
) implements CustomPacketPayload {
	public static final int MAX_ENTRIES = 256;
	public static final Type<OpenAdminGalleryPayload> TYPE = new Type<>(EndlessPaintingsMod.id("open_admin_gallery"));

	public record Entry(
			String hash,
			String authorName,
			int width,
			int height,
			long sizeBytes,
			boolean banned
	) {
		public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.stringUtf8(64), Entry::hash,
				ByteBufCodecs.stringUtf8(32), Entry::authorName,
				ByteBufCodecs.VAR_INT, Entry::width,
				ByteBufCodecs.VAR_INT, Entry::height,
				ByteBufCodecs.VAR_LONG, Entry::sizeBytes,
				ByteBufCodecs.BOOL, Entry::banned,
				Entry::new
		);
	}

	public static final StreamCodec<ByteBuf, OpenAdminGalleryPayload> STREAM_CODEC = StreamCodec.composite(
			Entry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ENTRIES)), OpenAdminGalleryPayload::entries,
			ByteBufCodecs.VAR_LONG, OpenAdminGalleryPayload::totalUsedBytes,
			ByteBufCodecs.VAR_LONG, OpenAdminGalleryPayload::diskQuotaBytes,
			OpenAdminGalleryPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
