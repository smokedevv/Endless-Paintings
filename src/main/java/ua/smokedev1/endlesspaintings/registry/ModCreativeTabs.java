package ua.smokedev1.endlesspaintings.registry;

import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

public final class ModCreativeTabs {
	public static final CreativeModeTab MAIN = Registry.register(
			BuiltInRegistries.CREATIVE_MODE_TAB,
			EndlessPaintingsMod.id("main"),
			FabricItemGroup.builder()
					.title(Component.translatable("itemGroup.endless_paintings.main"))
					.icon(() -> new ItemStack(ModItems.EASEL))
					.displayItems((params, output) -> {
						output.accept(ModItems.EASEL);
						output.accept(ModItems.BLANK_CANVAS);
						output.accept(ModItems.OAK_FRAME);
						output.accept(ModItems.DARK_OAK_FRAME);
						output.accept(ModItems.IRON_FRAME);
						output.accept(ModItems.GOLD_FRAME);
						output.accept(ModItems.COPPER_FRAME);
						output.accept(ModItems.NETHERITE_FRAME);
					})
					.build()
	);

	private ModCreativeTabs() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
