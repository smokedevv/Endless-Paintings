package ua.smokedev1.endlesspaintings.item;

import net.minecraft.world.item.Item;
import ua.smokedev1.endlesspaintings.data.FrameStyle;

/**
 * Craftable ornate picture frame item. Right-click any hung CustomPaintingEntity to apply.
 */
public final class PaintingFrameItem extends Item {
	private final FrameStyle style;

	public PaintingFrameItem(FrameStyle style, Properties properties) {
		super(properties);
		this.style = style;
	}

	public FrameStyle getStyle() {
		return style;
	}
}
