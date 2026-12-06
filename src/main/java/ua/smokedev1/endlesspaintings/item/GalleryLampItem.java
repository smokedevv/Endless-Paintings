package ua.smokedev1.endlesspaintings.item;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;

/**
 * Brass Gallery Lamp item. Cannot be placed freely on walls — right-click a hung painting to mount it above.
 */
public final class GalleryLampItem extends BlockItem {
	public GalleryLampItem(Block block, Properties properties) {
		super(block, properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		// Prevent arbitrary wall placement; lamp mounts exclusively via CustomPaintingEntity.interact()
		return InteractionResult.PASS;
	}
}
