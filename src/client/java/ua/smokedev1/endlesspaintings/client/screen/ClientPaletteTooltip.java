package ua.smokedev1.endlesspaintings.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import ua.smokedev1.endlesspaintings.item.PaletteTooltipData;

import java.util.List;

/**
 * Renders a compact walnut-framed grid of the colors saved inside an Artist's Palette item tooltip.
 */
public final class ClientPaletteTooltip implements ClientTooltipComponent {
	private static final int COLS = 8;
	private static final int SWATCH = 9;
	private static final int GAP = 1;
	private static final int PAD = 3;

	private final List<Integer> colors;
	private final int rows;

	public ClientPaletteTooltip(PaletteTooltipData data) {
		this.colors = data.palette().colors();
		this.rows = colors.isEmpty() ? 0 : Math.min(6, (colors.size() + COLS - 1) / COLS);
	}

	@Override
	public int getHeight() {
		if (rows == 0) return 0;
		return PAD * 2 + rows * SWATCH + (rows - 1) * GAP + 4;
	}

	@Override
	public int getWidth(Font font) {
		if (rows == 0) return 0;
		int cols = Math.min(COLS, colors.size());
		return PAD * 2 + cols * SWATCH + (cols - 1) * GAP + 2;
	}

	@Override
	public void renderImage(Font font, int x, int y, GuiGraphics g) {
		if (rows == 0) return;
		int cols = Math.min(COLS, colors.size());
		int w = PAD * 2 + cols * SWATCH + (cols - 1) * GAP;
		int h = PAD * 2 + rows * SWATCH + (rows - 1) * GAP;
		int fx = x;
		int fy = y + 2;

		g.fill(fx, fy, fx + w, fy + h, 0xFF3A2414);
		g.fill(fx + 1, fy + 1, fx + w - 1, fy + h - 1, 0xFFC49A48);
		g.fill(fx + 2, fy + 2, fx + w - 2, fy + h - 2, 0xFF4E3320);

		for (int i = 0; i < colors.size() && i < COLS * 6; i++) {
			int col = i % COLS;
			int row = i / COLS;
			int sx = fx + PAD + col * (SWATCH + GAP);
			int sy = fy + PAD + row * (SWATCH + GAP);
			int argb = 0xFF000000 | (colors.get(i) & 0x00FFFFFF);
			g.fill(sx, sy, sx + SWATCH, sy + SWATCH, argb);
			g.fill(sx, sy, sx + SWATCH, sy + 1, 0x33FFFFFF);
		}
	}
}
