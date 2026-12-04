package ua.smokedev1.endlesspaintings.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.entity.CustomPaintingEntity;

public final class ModEntities {
	public static final EntityType<CustomPaintingEntity> CUSTOM_PAINTING = Registry.register(
			BuiltInRegistries.ENTITY_TYPE,
			EndlessPaintingsMod.id("custom_painting"),
			EntityType.Builder.<CustomPaintingEntity>of(CustomPaintingEntity::new, MobCategory.MISC)
					.sized(0.5F, 0.5F)
					.clientTrackingRange(10)
					.updateInterval(Integer.MAX_VALUE)
					.build()
	);

	private ModEntities() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
