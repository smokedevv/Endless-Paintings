package ua.smokedev1.endlesspaintings.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.FrameStyle;
import ua.smokedev1.endlesspaintings.item.BanStickItem;
import ua.smokedev1.endlesspaintings.item.BlankCanvasItem;
import ua.smokedev1.endlesspaintings.item.CustomPaintingItem;
import ua.smokedev1.endlesspaintings.item.PaintingFrameItem;

public final class ModItems {
	public static final Item BLANK_CANVAS = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("blank_canvas"),
			new BlankCanvasItem(new Item.Properties().stacksTo(16))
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

	// Admin-only moderation stick (not in creative tab, no recipe — command only)
	public static final Item BAN_STICK = Registry.register(
			BuiltInRegistries.ITEM,
			EndlessPaintingsMod.id("ban_stick"),
			new BanStickItem(new Item.Properties().stacksTo(1))
	);

	// Craftable ornate picture frames
	public static final Item OAK_FRAME = registerFrame(FrameStyle.OAK);
	public static final Item DARK_OAK_FRAME = registerFrame(FrameStyle.DARK_OAK);
	public static final Item IRON_FRAME = registerFrame(FrameStyle.IRON);
	public static final Item GOLD_FRAME = registerFrame(FrameStyle.GOLD);
	public static final Item COPPER_FRAME = registerFrame(FrameStyle.COPPER);
	public static final Item NETHERITE_FRAME = registerFrame(FrameStyle.NETHERITE);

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
