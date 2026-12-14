package ua.smokedev1.endlesspaintings.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.block.DeskFrameBlockEntity;
import ua.smokedev1.endlesspaintings.block.EaselBlockEntity;

public final class ModBlockEntities {
	public static final BlockEntityType<EaselBlockEntity> EASEL = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE,
			EndlessPaintingsMod.id("easel"),
			BlockEntityType.Builder.of(EaselBlockEntity::new, ModBlocks.EASEL).build(null)
	);

	public static final BlockEntityType<DeskFrameBlockEntity> DESK_FRAME = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE,
			EndlessPaintingsMod.id("desk_frame"),
			BlockEntityType.Builder.of(DeskFrameBlockEntity::new, ModBlocks.DESK_FRAME).build(null)
	);

	public static final BlockEntityType<ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity> VELVET_STANCHION = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE,
			EndlessPaintingsMod.id("velvet_stanchion"),
			BlockEntityType.Builder.of(ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity::new, ModBlocks.VELVET_STANCHION).build(null)
	);

	private ModBlockEntities() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
