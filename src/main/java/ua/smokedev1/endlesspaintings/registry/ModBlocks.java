package ua.smokedev1.endlesspaintings.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.block.EaselBlock;

public final class ModBlocks {
	public static final Block EASEL = Registry.register(
			BuiltInRegistries.BLOCK,
			EndlessPaintingsMod.id("easel"),
			new EaselBlock(BlockBehaviour.Properties.of()
					.mapColor(MapColor.WOOD)
					.strength(2.0F)
					.sound(SoundType.WOOD)
					.noOcclusion()
					.pushReaction(PushReaction.DESTROY))
	);

	private ModBlocks() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
