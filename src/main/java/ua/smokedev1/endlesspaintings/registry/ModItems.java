package ua.smokedev1.endlesspaintings.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.FrameStyle;
import ua.smokedev1.endlesspaintings.item.ArtistPaletteItem;
import ua.smokedev1.endlesspaintings.item.BlankCanvasItem;
import ua.smokedev1.endlesspaintings.item.CustomPaintingItem;
import ua.smokedev1.endlesspaintings.item.EaselPaintItem;
import ua.smokedev1.endlesspaintings.item.GalleryLampItem;
import ua.smokedev1.endlesspaintings.item.PaintBucketItem;
import ua.smokedev1.endlesspaintings.item.PaintingFrameItem;
import ua.smokedev1.endlesspaintings.item.UnfinishedPaintingItem;

public final class ModItems {
	public static final Item BLANK_CANVAS = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("blank_canvas"),
			new BlankCanvasItem(new Item.Properties().stacksTo(16))
	);

	public static final Item UNFINISHED_PAINTING = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("unfinished_painting"),
			new UnfinishedPaintingItem(new Item.Properties().stacksTo(1))
	);

	public static final Item CUSTOM_PAINTING = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("custom_painting"),
			new CustomPaintingItem(new Item.Properties().stacksTo(1))
	);

	public static final Item EASEL = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("easel"),
			new BlockItem(ModBlocks.EASEL, new Item.Properties())
	);

	public static final Item COPY_TABLE = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("copy_table"),
			new BlockItem(ModBlocks.COPY_TABLE, new Item.Properties())
	);

	public static final Item PAINT_BUCKET = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("paint_bucket"),
			new PaintBucketItem(new Item.Properties().stacksTo(1)
					.component(ModDataComponents.PAINT_BUCKET_DATA, ua.smokedev1.endlesspaintings.data.PaintBucketData.empty()))
	);

	public static final Item EASEL_PAINT = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("easel_paint"),
			new EaselPaintItem(new Item.Properties().stacksTo(64)
					.component(ModDataComponents.EASEL_PAINT_DATA, ua.smokedev1.endlesspaintings.data.EaselPaintData.DEFAULT))
	);

	public static final Item DESK_FRAME = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("desk_frame"),
			new BlockItem(ModBlocks.DESK_FRAME, new Item.Properties())
	);

	public static final Item GALLERY_LAMP = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("gallery_lamp"),
			new GalleryLampItem(ModBlocks.GALLERY_LAMP, new Item.Properties())
	);

	public static final Item VELVET_STANCHION = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("velvet_stanchion"),
			new ua.smokedev1.endlesspaintings.item.VelvetStanchionItem(ModBlocks.VELVET_STANCHION, new Item.Properties())
	);

	public static final Item ARTIST_ALBUM = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("artist_album"),
			new ua.smokedev1.endlesspaintings.item.AlbumItem(new Item.Properties().stacksTo(1))
	);

	public static final Item ARTIST_PALETTE = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("artist_palette"),
			new ArtistPaletteItem(new Item.Properties().stacksTo(1)
					.component(ModDataComponents.PALETTE_DATA, ua.smokedev1.endlesspaintings.data.PaletteData.empty()))
	);

	// Picture frame styles (10 basic wood frames + 14 decorative/dimensional/holiday frames; FRAMELESS is utility-only)
	public static final Item OAK_FRAME = registerFrame(FrameStyle.OAK);
	public static final Item SPRUCE_FRAME = registerFrame(FrameStyle.SPRUCE);
	public static final Item BIRCH_FRAME = registerFrame(FrameStyle.BIRCH);
	public static final Item JUNGLE_FRAME = registerFrame(FrameStyle.JUNGLE);
	public static final Item ACACIA_FRAME = registerFrame(FrameStyle.ACACIA);
	public static final Item DARK_OAK_FRAME = registerFrame(FrameStyle.DARK_OAK);
	public static final Item MANGROVE_FRAME = registerFrame(FrameStyle.MANGROVE);
	public static final Item CHERRY_FRAME = registerFrame(FrameStyle.CHERRY);
	public static final Item BAMBOO_FRAME = registerFrame(FrameStyle.BAMBOO);
	public static final Item WARPED_FRAME = registerFrame(FrameStyle.WARPED);
	public static final Item GOLD_FRAME = registerFrame(FrameStyle.GOLD);
	public static final Item COPPER_FRAME = registerFrame(FrameStyle.COPPER);
	public static final Item IRON_FRAME = registerFrame(FrameStyle.IRON);
	public static final Item AMETHYST_FRAME = registerFrame(FrameStyle.AMETHYST);
	public static final Item IVORY_FRAME = registerFrame(FrameStyle.IVORY);
	public static final Item NETHERITE_FRAME = registerFrame(FrameStyle.NETHERITE);
	public static final Item CRIMSON_FRAME = registerFrame(FrameStyle.CRIMSON);
	public static final Item SOUL_FIRE_FRAME = registerFrame(FrameStyle.SOUL_FIRE);
	public static final Item END_CHORUS_FRAME = registerFrame(FrameStyle.END_CHORUS);
	public static final Item END_CRYSTAL_FRAME = registerFrame(FrameStyle.END_CRYSTAL);
	public static final Item PRISMARINE_FRAME = registerFrame(FrameStyle.PRISMARINE);
	public static final Item SCULK_FRAME = registerFrame(FrameStyle.SCULK);
	public static final Item FESTIVE_GARLAND_FRAME = registerFrame(FrameStyle.FESTIVE_GARLAND);
	public static final Item FROST_ICE_FRAME = registerFrame(FrameStyle.FROST_ICE);

	// Internal Creative Tab section dividers & row alignment spacers (unobtainable in survival, non-clickable)
	public static final Item TAB_SPACER = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("tab_spacer"),
			new Item(new Item.Properties().stacksTo(1))
	);
	public static final Item HEADER_STUDIO = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("tab_header_studio"),
			new Item(new Item.Properties().stacksTo(1))
	);
	public static final Item HEADER_FRAMES = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("tab_header_frames"),
			new Item(new Item.Properties().stacksTo(1))
	);

	private static Item registerFrame(FrameStyle style) {
		return Registry.register(
				BuiltInRegistries.ITEM,
				EndlessPaintingsMod.id(style.getSerializedName() + "_frame"),
				new PaintingFrameItem(style, new Item.Properties().stacksTo(16))
		);
	}

	private ModItems() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
