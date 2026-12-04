package ua.smokedev1.endlesspaintings.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.block.EaselBlockEntity;

public final class ModBlockEntities {
	public static final BlockEntityType<EaselBlockEntity> EASEL = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE,
			EndlessPaintingsMod.id("easel"),
			BlockEntityType.Builder.of(EaselBlockEntity::new, ModBlocks.EASEL).build(null)
	);

	private ModBlockEntities() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
