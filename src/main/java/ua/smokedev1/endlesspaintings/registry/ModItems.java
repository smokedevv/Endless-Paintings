package ua.smokedev1.endlesspaintings.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.item.BlankCanvasItem;
import ua.smokedev1.endlesspaintings.item.CustomPaintingItem;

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

	private ModItems() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
