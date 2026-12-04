package ua.smokedev1.endlesspaintings.registry;

import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.MenuType;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.menu.EaselMenu;

public final class ModMenus {
	public static final MenuType<EaselMenu> EASEL = Registry.register(
			BuiltInRegistries.MENU,
			EndlessPaintingsMod.id("easel"),
			new ExtendedScreenHandlerType<>(EaselMenu::new, BlockPos.STREAM_CODEC)
	);

	private ModMenus() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
