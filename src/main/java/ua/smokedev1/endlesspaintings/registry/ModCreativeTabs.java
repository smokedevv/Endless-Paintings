package ua.smokedev1.endlesspaintings.registry;

import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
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
						// Section 1: Studio (9-slot header banner row + items padded to 9)
						acceptRow(output, ModItems.HEADER_STUDIO, 9);
						output.accept(ModItems.EASEL);
						output.accept(ModItems.COPY_TABLE);
						output.accept(ModItems.DESK_FRAME);
						output.accept(ModItems.GALLERY_LAMP);
						output.accept(ModItems.BLANK_CANVAS);
						output.accept(ModItems.PAINT_CAN);
						output.accept(ModItems.PAINT_BUCKET);
						output.accept(ModItems.EASEL_PAINT);
						acceptRow(output, ModItems.TAB_SPACER, 1);

						// Section 2: Picture Frames (9-slot header banner row + 8 material frames)
						acceptRow(output, ModItems.HEADER_FRAMES, 9);
						output.accept(ModItems.OAK_FRAME);
						output.accept(ModItems.DARK_OAK_FRAME);
						output.accept(ModItems.GOLD_FRAME);
						output.accept(ModItems.COPPER_FRAME);
						output.accept(ModItems.IRON_FRAME);
						output.accept(ModItems.AMETHYST_FRAME);
						output.accept(ModItems.IVORY_FRAME);
						output.accept(ModItems.NETHERITE_FRAME);
						output.accept(ModItems.CRIMSON_FRAME);
						output.accept(ModItems.SOUL_FIRE_FRAME);
					})
					.build()
	);

	private static void acceptRow(CreativeModeTab.Output output, Item item, int count) {
		for (int i = 0; i < count; i++) {
			ItemStack stack = new ItemStack(item);
			net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
			tag.putInt("ep_slot", i);
			stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
					net.minecraft.world.item.component.CustomData.of(tag));
			stack.set(net.minecraft.core.component.DataComponents.HIDE_TOOLTIP, net.minecraft.util.Unit.INSTANCE);
			output.accept(stack, CreativeModeTab.TabVisibility.PARENT_TAB_ONLY);
		}
	}

	private ModCreativeTabs() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
