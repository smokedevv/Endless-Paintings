package ua.smokedev1.endlesspaintings.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import ua.smokedev1.endlesspaintings.client.EndlessPaintingsClient;
import ua.smokedev1.endlesspaintings.client.texture.ClientImageManager;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.item.PaintingTooltipData;

/**
 * Renders a live, aspect-preserving framed preview of a Custom Painting directly inside its item tooltip!
 */
public final class ClientPaintingTooltip implements ClientTooltipComponent {
	private static final int MAX_PREVIEW_SIDE = 72;
	private static final int FRAME_PAD = 3;

	private final PaintingData data;
	private final int imgW;
	private final int imgH;

	public ClientPaintingTooltip(PaintingTooltipData tooltipData) {
		this.data = tooltipData.data();
		int bw = Math.max(1, data.widthBlocks());
		int bh = Math.max(1, data.heightBlocks());
		float scale = Math.min(MAX_PREVIEW_SIDE / (float) bw, MAX_PREVIEW_SIDE / (float) bh);
		this.imgW = Math.max(18, Math.round(bw * scale));
		this.imgH = Math.max(18, Math.round(bh * scale));
	}

	@Override
	public int getHeight() {
		return imgH + FRAME_PAD * 2 + 4;
	}

	@Override
	public int getWidth(Font font) {
		return imgW + FRAME_PAD * 2 + 2;
	}

	@Override
	public void renderImage(Font font, int x, int y, GuiGraphics g) {
		int fx = x;
		int fy = y + 2;
		int fw = imgW + FRAME_PAD * 2;
		int fh = imgH + FRAME_PAD * 2;

		// Miniature oak + brass gallery frame inside tooltip
		g.fill(fx, fy, fx + fw, fy + fh, 0xFF3B2616);
		g.fill(fx + 1, fy + 1, fx + fw - 1, fy + fh - 1, 0xFF8C633B);
		g.fill(fx + 2, fy + 2, fx + fw - 2, fy + fh - 2, 0xFF2D1E13);
		// Brass corner pins
		g.fill(fx + 1, fy + 1, fx + 2, fy + 2, 0xFFE3BC63);
		g.fill(fx + fw - 2, fy + 1, fx + fw - 1, fy + 2, 0xFFE3BC63);
		g.fill(fx + 1, fy + fh - 2, fx + 2, fy + fh - 1, 0xFFE3BC63);
		g.fill(fx + fw - 2, fy + fh - 2, fx + fw - 1, fy + fh - 1, 0xFFE3BC63);

		ClientImageManager.ResolvedTexture resolved = EndlessPaintingsClient.getImageManager().resolveForRender(data.hash());
		int tw = resolved.width() > 0 ? resolved.width() : 32;
		int th = resolved.height() > 0 ? resolved.height() : 32;
		g.blit(resolved.location(), fx + FRAME_PAD, fy + FRAME_PAD, imgW, imgH, 0.0f, 0.0f, tw, th, tw, th);
	}
}
