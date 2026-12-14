package ua.smokedev1.endlesspaintings.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import ua.smokedev1.endlesspaintings.client.EndlessPaintingsClient;
import ua.smokedev1.endlesspaintings.client.texture.ClientImageManager;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.item.PaintingTooltipData;

/**
 * Renders a live, aspect-preserving framed preview of a Custom Painting inside its item tooltip
 * when the player holds [Shift], keeping regular inventory browsing clean and compact.
 */
public final class ClientPaintingTooltip implements ClientTooltipComponent {
	private static final int MAX_PREVIEW_SIDE = 84;
	private static final int FRAME_PAD = 4;

	private final PaintingData data;
	private final int imgW;
	private final int imgH;

	public ClientPaintingTooltip(PaintingTooltipData tooltipData) {
		this.data = tooltipData.data();
		int bw = Math.max(1, data.widthBlocks());
		int bh = Math.max(1, data.heightBlocks());
		float scale = Math.min(MAX_PREVIEW_SIDE / (float) bw, MAX_PREVIEW_SIDE / (float) bh);
		this.imgW = Math.max(20, Math.round(bw * scale));
		this.imgH = Math.max(20, Math.round(bh * scale));
	}

	@Override
	public int getHeight() {
		if (!Screen.hasShiftDown()) return 0;
		return imgH + FRAME_PAD * 2 + 6;
	}

	@Override
	public int getWidth(Font font) {
		if (!Screen.hasShiftDown()) return 0;
		return imgW + FRAME_PAD * 2 + 2;
	}

	@Override
	public void renderImage(Font font, int x, int y, GuiGraphics g) {
		if (!Screen.hasShiftDown()) return;
		int fx = x;
		int fy = y + 3;
		int fw = imgW + FRAME_PAD * 2;
		int fh = imgH + FRAME_PAD * 2;

		// Miniature antique-walnut & gilded-brass museum frame inside tooltip
		g.fill(fx, fy, fx + fw, fy + fh, 0xFF2B1A0E);
		g.fill(fx + 1, fy + 1, fx + fw - 1, fy + fh - 1, 0xFF8C5E34);
		g.fill(fx + 2, fy + 2, fx + fw - 2, fy + fh - 2, 0xFFD4A84E);
		g.fill(fx + 3, fy + 3, fx + fw - 3, fy + fh - 3, 0xFF2D1E13);
		// Gleaming brass corner studs
		g.fill(fx + 1, fy + 1, fx + 3, fy + 3, 0xFFF4D47E);
		g.fill(fx + fw - 3, fy + 1, fx + fw - 1, fy + 3, 0xFFF4D47E);
		g.fill(fx + 1, fy + fh - 3, fx + 3, fy + fh - 1, 0xFFF4D47E);
		g.fill(fx + fw - 3, fy + fh - 3, fx + fw - 1, fy + fh - 1, 0xFFF4D47E);

		ClientImageManager.ResolvedTexture resolved = EndlessPaintingsClient.getImageManager().resolveForRender(data.hash());
		int tw = resolved.width() > 0 ? resolved.width() : 32;
		int th = resolved.height() > 0 ? resolved.height() : 32;
		float u0 = data.cropU0() * tw;
		float v0 = data.cropV0() * th;
		int rw = Math.max(1, Math.round((data.cropU1() - data.cropU0()) * tw));
		int rh = Math.max(1, Math.round((data.cropV1() - data.cropV0()) * th));
		g.blit(resolved.location(), fx + FRAME_PAD, fy + FRAME_PAD, imgW, imgH, u0, v0, rw, rh, tw, th);
	}
}
