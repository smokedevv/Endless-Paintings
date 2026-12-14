package ua.smokedev1.endlesspaintings.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.PaintingData;

import java.util.UUID;

public final class ModDataComponents {
	public static final DataComponentType<PaintingData> PAINTING_DATA = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE,
			EndlessPaintingsMod.id("painting_data"),
			DataComponentType.<PaintingData>builder()
					.persistent(PaintingData.CODEC)
					.networkSynchronized(PaintingData.STREAM_CODEC)
					.build()
	);

	public static final DataComponentType<UUID> DRAFT_ID = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE,
			EndlessPaintingsMod.id("draft_id"),
			DataComponentType.<UUID>builder()
					.persistent(UUIDUtil.CODEC)
					.networkSynchronized(UUIDUtil.STREAM_CODEC)
					.build()
	);

	public static final DataComponentType<Integer> PAINT_AMOUNT = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE,
			EndlessPaintingsMod.id("paint_amount"),
			DataComponentType.<Integer>builder()
					.persistent(com.mojang.serialization.Codec.INT)
					.networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT)
					.build()
	);

	public static final DataComponentType<ua.smokedev1.endlesspaintings.data.PaintBucketData> PAINT_BUCKET_DATA = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE,
			EndlessPaintingsMod.id("paint_bucket"),
			DataComponentType.<ua.smokedev1.endlesspaintings.data.PaintBucketData>builder()
					.persistent(ua.smokedev1.endlesspaintings.data.PaintBucketData.CODEC)
					.networkSynchronized(ua.smokedev1.endlesspaintings.data.PaintBucketData.STREAM_CODEC)
					.build()
	);

	public static final DataComponentType<ua.smokedev1.endlesspaintings.data.EaselPaintData> EASEL_PAINT_DATA = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE,
			EndlessPaintingsMod.id("easel_paint"),
			DataComponentType.<ua.smokedev1.endlesspaintings.data.EaselPaintData>builder()
					.persistent(ua.smokedev1.endlesspaintings.data.EaselPaintData.CODEC)
					.networkSynchronized(ua.smokedev1.endlesspaintings.data.EaselPaintData.STREAM_CODEC)
					.build()
	);

	public static final DataComponentType<ua.smokedev1.endlesspaintings.data.AlbumData> ALBUM_DATA = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE,
			EndlessPaintingsMod.id("album_data"),
			DataComponentType.<ua.smokedev1.endlesspaintings.data.AlbumData>builder()
					.persistent(ua.smokedev1.endlesspaintings.data.AlbumData.CODEC)
					.networkSynchronized(ua.smokedev1.endlesspaintings.data.AlbumData.STREAM_CODEC)
					.build()
	);

	public static final DataComponentType<ua.smokedev1.endlesspaintings.data.PaletteData> PALETTE_DATA = Registry.register(
			BuiltInRegistries.DATA_COMPONENT_TYPE,
			EndlessPaintingsMod.id("palette_data"),
			DataComponentType.<ua.smokedev1.endlesspaintings.data.PaletteData>builder()
					.persistent(ua.smokedev1.endlesspaintings.data.PaletteData.CODEC)
					.networkSynchronized(ua.smokedev1.endlesspaintings.data.PaletteData.STREAM_CODEC)
					.build()
	);

	private ModDataComponents() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
