package ua.smokedev1.endlesspaintings.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import ua.smokedev1.endlesspaintings.item.RopeColorTooltipData;

/**
 * Renders a miniature braided velvet rope with golden brass end-clasps and the coloured rope label
 * inside the Velvet Stanchion item tooltip.
 */
public final class ClientRopeColorTooltip implements ClientTooltipComponent {
	private static final int ROPE_W = 24;
	private static final int GAP = 5;

	private final int rgb;
	private final net.minecraft.network.chat.Component label;

	public ClientRopeColorTooltip(RopeColorTooltipData data) {
		this.rgb = data.rgb() & 0x00FFFFFF;
		this.label = data.colorName();
	}

	@Override
	public int getHeight() {
		return 13;
	}

	@Override
	public int getWidth(Font font) {
		return ROPE_W + GAP + font.width(label) + 2;
	}

	@Override
	public void renderImage(Font font, int x, int y, GuiGraphics g) {
		int ry = y + 3;
		int r = (rgb >> 16) & 0xFF;
		int gr = (rgb >> 8) & 0xFF;
		int b = rgb & 0xFF;

		int mid = 0xFF000000 | (r << 16) | (gr << 8) | b;
		int hi = 0xFF000000
				| (Math.min(255, r + 42) << 16)
				| (Math.min(255, gr + 42) << 8)
				| Math.min(255, b + 42);
		int sh = 0xFF000000
				| ((r * 165 / 255) << 16)
				| ((gr * 165 / 255) << 8)
				| (b * 165 / 255);

		// Golden brass snap-hook clasps on both ends
		g.fill(x, ry, x + 3, ry + 4, 0xFF8C5A16);
		g.fill(x, ry, x + 2, ry + 3, 0xFFF2CF66);
		g.fill(x + ROPE_W - 3, ry, x + ROPE_W, ry + 4, 0xFF8C5A16);
		g.fill(x + ROPE_W - 3, ry, x + ROPE_W - 1, ry + 3, 0xFFF2CF66);

		// Gently draped braided velvet rope between the clasps
		for (int px = 3; px < ROPE_W - 3; px++) {
			int sag = (px >= 7 && px <= ROPE_W - 8) ? 2 : 1;
			int py = ry + sag;
			boolean twist = ((px + sag) & 1) == 0;
			g.fill(x + px, py, x + px + 1, py + 1, twist ? hi : mid);
			g.fill(x + px, py + 1, x + px + 1, py + 2, twist ? mid : sh);
			g.fill(x + px, py + 2, x + px + 1, py + 3, sh);
		}

		// Legible brightened tint for the colour name on the dark tooltip background
		int tr = Math.max(110, Math.min(255, r + 52));
		int tg = Math.max(105, Math.min(255, gr + 52));
		int tb = Math.max(105, Math.min(255, b + 52));
		int textColor = 0xFF000000 | (tr << 16) | (tg << 8) | tb;
		g.drawString(font, label, x + ROPE_W + GAP, y + 2, textColor, true);
	}
}
