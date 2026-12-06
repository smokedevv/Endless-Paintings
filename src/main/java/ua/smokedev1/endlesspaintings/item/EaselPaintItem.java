package ua.smokedev1.endlesspaintings.item;

import net.minecraft.world.item.Item;

/**
 * Concentrated artist's paint loaded into a Paint Bucket (+1,024 px per unit).
 */
public final class EaselPaintItem extends Item {
	public static final int PAINT_PER_UNIT = 1024;

	public EaselPaintItem(Properties properties) {
		super(properties);
	}
}
