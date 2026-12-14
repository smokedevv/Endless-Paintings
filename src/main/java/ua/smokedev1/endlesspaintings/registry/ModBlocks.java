package ua.smokedev1.endlesspaintings.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.block.CopyTableBlock;
import ua.smokedev1.endlesspaintings.block.DeskFrameBlock;
import ua.smokedev1.endlesspaintings.block.EaselBlock;
import ua.smokedev1.endlesspaintings.block.GalleryLampBlock;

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

	public static final Block COPY_TABLE = Registry.register(
			BuiltInRegistries.BLOCK,
			EndlessPaintingsMod.id("copy_table"),
			new CopyTableBlock(BlockBehaviour.Properties.of()
					.mapColor(MapColor.WOOD)
					.strength(2.5F)
					.sound(SoundType.WOOD)
					.noOcclusion())
	);

	public static final Block DESK_FRAME = Registry.register(
			BuiltInRegistries.BLOCK,
			EndlessPaintingsMod.id("desk_frame"),
			new DeskFrameBlock(BlockBehaviour.Properties.of()
					.mapColor(MapColor.WOOD)
					.strength(1.0F)
					.sound(SoundType.WOOD)
					.noOcclusion())
	);

	public static final Block GALLERY_LAMP = Registry.register(
			BuiltInRegistries.BLOCK,
			EndlessPaintingsMod.id("gallery_lamp"),
			new GalleryLampBlock(BlockBehaviour.Properties.of()
					.mapColor(MapColor.GOLD)
					.strength(1.0F)
					.sound(SoundType.LANTERN)
					.noOcclusion()
					.lightLevel(state -> state.getValue(GalleryLampBlock.LIT) ? 13 : 0))
	);

	public static final Block VELVET_STANCHION = Registry.register(
			BuiltInRegistries.BLOCK,
			EndlessPaintingsMod.id("velvet_stanchion"),
			new ua.smokedev1.endlesspaintings.block.VelvetStanchionBlock(BlockBehaviour.Properties.of()
					.mapColor(MapColor.GOLD)
					.strength(1.5F)
					.sound(SoundType.METAL)
					.noOcclusion()
					.dynamicShape()
					.pushReaction(PushReaction.DESTROY))
	);

	public static final Block VELVET_ROPE_SPAN = Registry.register(
			BuiltInRegistries.BLOCK,
			EndlessPaintingsMod.id("velvet_rope_span"),
			new ua.smokedev1.endlesspaintings.block.VelvetRopeSpanBlock(BlockBehaviour.Properties.of()
					.mapColor(MapColor.COLOR_RED)
					.strength(-1.0F, 3600000.0F)
					.sound(SoundType.WOOL)
					.noOcclusion()
					.dynamicShape()
					.noLootTable()
					.pushReaction(PushReaction.DESTROY))
	);

	private ModBlocks() {
	}

	public static void init() {
		// Triggers static initialization
	}
}
