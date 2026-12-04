package ua.smokedev1.endlesspaintings.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.data.PaintingSize;
import ua.smokedev1.endlesspaintings.image.PinnedHttpsClient;
import ua.smokedev1.endlesspaintings.menu.EaselMenu;
import ua.smokedev1.endlesspaintings.network.payload.ApplyPaintingPayload;
import ua.smokedev1.endlesspaintings.network.payload.PreviewResultPayload;
import ua.smokedev1.endlesspaintings.network.payload.RequestPreviewPayload;

import java.io.ByteArrayInputStream;
import java.util.List;

/**
 * Artisanal warm-oak & unbleached-linen Easel GUI.
 * Supports all states: empty, canvas inserted, typing, checking (pixel indicator),
 * live-framed preview OK (all 8 sizes x 3 fit modes), and localized error reasons.
 * Full keyboard navigation: Tab, Enter (in URL box), Ctrl+V, Esc.
 */
public final class EaselScreen extends AbstractContainerScreen<EaselMenu> {
	private static final ResourceLocation BG_TEXTURE = EndlessPaintingsMod.id("textures/gui/easel.png");
	private static final ResourceLocation PREVIEW_TEX_ID = EndlessPaintingsMod.id("dynamic/easel_preview");

	// Palette colors (warm artisanal, zero neon, zero pure black)
	private static final int COL_INK = 0x3B2818;
	private static final int COL_INK_MUTED = 0x6B492A;
	private static final int COL_ERROR = 0x9E2B25;
	private static final int COL_LINEN = 0xFFE8DFCE;

	// Preview inner canvas bounds relative to leftPos, topPos
	private static final int PREVIEW_X = 162;
	private static final int PREVIEW_Y = 24;
	private static final int PREVIEW_SIZE = 72;

	private enum PreviewState {
		IDLE,
		CHECKING,
		OK,
		ERROR
	}

	private EditBox urlBox;
	private EditBox titleBox;
	private ArtisanalButton checkButton;
	private ArtisanalButton createButton;
	private ArtisanalButton modeCycleButton;
	private final ArtisanalButton[] sizeButtons = new ArtisanalButton[PaintingSize.values().length];

	private PaintingSize selectedSize = PaintingSize.S2X2;
	private FitMode selectedFitMode = FitMode.CONTAIN;
	private PreviewState previewState = PreviewState.IDLE;
	private String activeToken = "";
	private String errorKey = "";
	private int previewOrigW = 0;
	private int previewOrigH = 0;
	private int requestSeq = 0;
	private long checkingStartedMs = 0L;

	private DynamicTexture previewTexture;
	private int previewTexW = 0;
	private int previewTexH = 0;

	// Interactive Photoshop-style crop (scroll to zoom 1x..8x, drag to pan, right-click to reset)
	private float cropZoom = 1.0F;
	private float cropCenterU = 0.5F;
	private float cropCenterV = 0.5F;
	private boolean draggingPreview = false;

	public EaselScreen(EaselMenu menu, Inventory playerInventory, Component title) {
		super(menu, playerInventory, title);
		this.imageWidth = 248;
		this.imageHeight = 210;
		this.titleLabelX = 8;
		this.titleLabelY = 7;
		this.inventoryLabelX = 44;
		this.inventoryLabelY = 119;
	}

	@Override
	protected void init() {
		super.init();

		String prevUrl = urlBox != null ? urlBox.getValue() : "";
		String prevTitle = titleBox != null ? titleBox.getValue() : "";

		// URL input box (borderless inside warm walnut recessed well — custom clipped hint)
		this.urlBox = new EditBox(this.font, leftPos + 41, topPos + 23, 106, 10, Component.translatable("gui.endless_paintings.url_label"));
		this.urlBox.setBordered(false);
		this.urlBox.setTextColor(0xF5EFE2);
		this.urlBox.setTextColorUneditable(0xB8A68C);
		this.urlBox.setMaxLength(PinnedHttpsClient.MAX_URL_LENGTH);
		this.urlBox.setValue(prevUrl);
		this.urlBox.setResponder(v -> {
			if (previewState == PreviewState.OK || previewState == PreviewState.ERROR) {
				invalidatePreview();
			}
		});
		this.addRenderableWidget(this.urlBox);

		// Check button (generous width for Ukrainian & English)
		this.checkButton = this.addRenderableWidget(new ArtisanalButton(
				leftPos + 38, topPos + 37, 74, 14,
				Component.translatable("gui.endless_paintings.check"),
				() -> submitCheck(),
				() -> false
		));

		// 8 Size buttons (2 rows x 4)
		PaintingSize[] sizes = PaintingSize.values();
		for (int i = 0; i < sizes.length; i++) {
			final PaintingSize size = sizes[i];
			int col = i % 4;
			int row = i / 4;
			sizeButtons[i] = this.addRenderableWidget(new ArtisanalButton(
					leftPos + 38 + col * 28,
					topPos + 54 + row * 14,
					26, 12,
					Component.literal(size.label()),
					() -> this.selectedSize = size,
					() -> this.selectedSize == size
			));
		}

		// Full-width FitMode cycle button (112px — fits "Режим: Розтягнути" cleanly with zero clipping!)
		this.modeCycleButton = this.addRenderableWidget(new ArtisanalButton(
				leftPos + 38,
				topPos + 84,
				112, 13,
				getFitModeButtonLabel(),
				() -> {
					FitMode[] all = FitMode.values();
					this.selectedFitMode = all[(this.selectedFitMode.ordinal() + 1) % all.length];
					this.modeCycleButton.setMessage(getFitModeButtonLabel());
				},
				() -> false
		));

		// Optional Title input box (borderless inside warm walnut recessed well — custom clipped hint)
		this.titleBox = new EditBox(this.font, leftPos + 41, topPos + 102, 106, 10, Component.translatable("gui.endless_paintings.title_label"));
		this.titleBox.setBordered(false);
		this.titleBox.setTextColor(0xF5EFE2);
		this.titleBox.setTextColorUneditable(0xB8A68C);
		this.titleBox.setMaxLength(PaintingData.MAX_TITLE_LENGTH);
		this.titleBox.setValue(prevTitle);
		this.addRenderableWidget(this.titleBox);

		// Create button directly below the wooden preview frame
		this.createButton = this.addRenderableWidget(new ArtisanalButton(
				leftPos + 156, topPos + 103, 84, 12,
				Component.translatable("gui.endless_paintings.create"),
				this::submitCreate,
				() -> false
		));

		this.setInitialFocus(this.urlBox);
		updateButtonStates();
	}

	private void submitCheck() {
		String raw = urlBox.getValue().trim();
		if (raw.isEmpty()) {
			setError("error.invalid_url");
			return;
		}
		if (!raw.regionMatches(true, 0, "https://", 0, 8)) {
			setError("error.https_only");
			return;
		}
		if (raw.length() > PinnedHttpsClient.MAX_URL_LENGTH) {
			setError("error.invalid_url");
			return;
		}

		this.requestSeq++;
		this.previewState = PreviewState.CHECKING;
		this.activeToken = "";
		this.errorKey = "";
		this.checkingStartedMs = System.currentTimeMillis();
		releasePreviewTexture();
		updateButtonStates();

		if (ClientPlayNetworking.canSend(RequestPreviewPayload.TYPE)) {
			ClientPlayNetworking.send(new RequestPreviewPayload(menu.containerId, requestSeq, raw));
		}
	}

	private void submitCreate() {
		if (previewState != PreviewState.OK || activeToken.isEmpty() || !menu.hasInputCanvas() || !menu.isOutputEmpty()) {
			return;
		}
		float[] crop = getCropRect();
		if (ClientPlayNetworking.canSend(ApplyPaintingPayload.TYPE)) {
			ClientPlayNetworking.send(new ApplyPaintingPayload(
					menu.containerId,
					activeToken,
					(byte) selectedSize.ordinal(),
					(byte) selectedFitMode.ordinal(),
					titleBox.getValue().trim(),
					crop[0], crop[1], crop[2], crop[3]
			));
		}
		// Token is single-use: invalidate immediately on client
		invalidatePreview();
	}

	public void onPreviewResult(PreviewResultPayload payload) {
		// seq == -1 is an out-of-band Apply error (e.g. token expired / disk full / no permission)
		if (payload.seq() != -1 && payload.seq() != this.requestSeq) {
			return;
		}
		if (payload.status() == PreviewResultPayload.STATUS_OK && payload.thumbnailPng().length > 0) {
			try {
				NativeImage img = NativeImage.read(new ByteArrayInputStream(payload.thumbnailPng()));
				releasePreviewTexture();
				this.previewTexW = img.getWidth();
				this.previewTexH = img.getHeight();
				this.previewTexture = new DynamicTexture(img);
				Minecraft.getInstance().getTextureManager().register(PREVIEW_TEX_ID, this.previewTexture);

				this.previewState = PreviewState.OK;
				this.activeToken = payload.token();
				this.previewOrigW = payload.origWidth();
				this.previewOrigH = payload.origHeight();
				this.errorKey = "";
			} catch (Exception e) {
				setError("error.corrupt_image");
			}
		} else {
			setError(payload.errorKey());
		}
		updateButtonStates();
	}

	private void setError(String key) {
		releasePreviewTexture();
		this.previewState = PreviewState.ERROR;
		this.activeToken = "";
		this.errorKey = (key == null || key.isEmpty()) ? "error.invalid_url" : key;
		updateButtonStates();
	}

	private void invalidatePreview() {
		releasePreviewTexture();
		this.previewState = PreviewState.IDLE;
		this.activeToken = "";
		this.errorKey = "";
		resetCrop();
		updateButtonStates();
	}

	private void resetCrop() {
		this.cropZoom = 1.0F;
		this.cropCenterU = 0.5F;
		this.cropCenterV = 0.5F;
		this.draggingPreview = false;
	}

	private float[] getCropRect() {
		float half = 0.5F / Math.max(1.0F, cropZoom);
		float cx = Math.max(half, Math.min(1.0F - half, cropCenterU));
		float cy = Math.max(half, Math.min(1.0F - half, cropCenterV));
		cropCenterU = cx;
		cropCenterV = cy;
		return new float[]{cx - half, cy - half, cx + half, cy + half};
	}

	private boolean isOverPreview(double mouseX, double mouseY) {
		int px = leftPos + PREVIEW_X;
		int py = topPos + PREVIEW_Y;
		return mouseX >= px && mouseX < px + PREVIEW_SIZE && mouseY >= py && mouseY < py + PREVIEW_SIZE;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (previewState == PreviewState.OK && isOverPreview(mouseX, mouseY)) {
			float factor = scrollY > 0 ? 1.18F : (1.0F / 1.18F);
			cropZoom = Math.max(1.0F, Math.min(8.0F, cropZoom * factor));
			getCropRect(); // clamps center
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (previewState == PreviewState.OK && isOverPreview(mouseX, mouseY)) {
			if (button == 1) { // Right-click resets zoom & pan
				resetCrop();
				return true;
			}
			if (button == 0) {
				draggingPreview = true;
				return true;
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (draggingPreview && button == 0 && previewState == PreviewState.OK) {
			float scale = PREVIEW_SIZE * Math.max(1.0F, cropZoom);
			cropCenterU -= (float) (dragX / scale);
			cropCenterV -= (float) (dragY / scale);
			getCropRect();
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (button == 0 && draggingPreview) {
			draggingPreview = false;
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	private void updateButtonStates() {
		if (checkButton != null) {
			checkButton.active = previewState != PreviewState.CHECKING && !urlBox.getValue().trim().isEmpty();
		}
		if (createButton != null) {
			createButton.active = previewState == PreviewState.OK
					&& !activeToken.isEmpty()
					&& menu.hasInputCanvas()
					&& menu.isOutputEmpty();
		}
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		updateButtonStates();
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.onClose();
			return true;
		}
		if (urlBox.isFocused()) {
			if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
				submitCheck();
				return true;
			}
			if (urlBox.keyPressed(keyCode, scanCode, modifiers)) {
				return true;
			}
			// Prevent inventory key ('E') from closing screen while typing
			if (this.minecraft != null && this.minecraft.options.keyInventory.matches(keyCode, scanCode)) {
				return true;
			}
		}
		if (titleBox.isFocused()) {
			if (titleBox.keyPressed(keyCode, scanCode, modifiers)) {
				return true;
			}
			if (this.minecraft != null && this.minecraft.options.keyInventory.matches(keyCode, scanCode)) {
				return true;
			}
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	protected void renderBg(GuiGraphics gfx, float partialTick, int mouseX, int mouseY) {
		RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
		gfx.blit(BG_TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);

		// Artisanal warm-linen recessed input wells for URL & Title boxes (matching GUI palette)
		drawInputWell(gfx, leftPos + 38, topPos + 20, 112, 14, urlBox != null && urlBox.isFocused());
		drawInputWell(gfx, leftPos + 38, topPos + 99, 112, 14, titleBox != null && titleBox.isFocused());

		// Draw strictly clipped placeholder hints when input boxes are empty
		if (urlBox != null && urlBox.getValue().isEmpty()) {
			drawClippedHint(gfx, Component.translatable("gui.endless_paintings.url_hint"), leftPos + 41, topPos + 23, 106);
		}
		if (titleBox != null && titleBox.getValue().isEmpty()) {
			drawClippedHint(gfx, Component.translatable("gui.endless_paintings.title_label"), leftPos + 41, topPos + 102, 106);
		}

		// Render preview area inside the wooden gallery frame
		int px = leftPos + PREVIEW_X;
		int py = topPos + PREVIEW_Y;
		switch (previewState) {
			case IDLE -> {
				Component msg = menu.hasInputCanvas()
						? Component.translatable("gui.endless_paintings.preview_idle")
						: Component.translatable("gui.endless_paintings.place_canvas");
				drawCenteredWrappedText(gfx, msg, px + 3, py + 22, PREVIEW_SIZE - 6, 4, COL_INK_MUTED);
			}
			case CHECKING -> {
				int step = (int) ((System.currentTimeMillis() - checkingStartedMs) / 400L) % 3;
				for (int i = 0; i < 3; i++) {
					int dx = px + 24 + i * 10;
					int dy = py + 26;
					int col = (i == step) ? 0xFF92683E : 0xFFBDAE94;
					gfx.fill(dx, dy, dx + 5, dy + 5, col);
				}
				drawCenteredWrappedText(gfx, Component.translatable("gui.endless_paintings.checking"),
						px + 3, py + 38, PREVIEW_SIZE - 6, 2, COL_INK_MUTED);
			}
			case OK -> renderFramedPreview(gfx, px, py);
			case ERROR -> {
				drawCenteredWrappedText(gfx, Component.translatable("gui.endless_paintings.invalid_link"),
						px + 3, py + 8, PREVIEW_SIZE - 6, 2, COL_ERROR);
				String fullKey = errorKey.startsWith("error.endless_paintings.")
						? errorKey
						: "error.endless_paintings." + errorKey.replace("error.", "");
				drawCenteredWrappedText(gfx, Component.translatable(fullKey),
						px + 3, py + 32, PREVIEW_SIZE - 6, 4, COL_INK_MUTED);
			}
		}
	}

	private Component getFitModeButtonLabel() {
		return Component.translatable("gui.endless_paintings.mode_label",
				Component.translatable(selectedFitMode.translationKey()));
	}

	private void drawClippedHint(GuiGraphics gfx, Component hint, int x, int y, int maxWidth) {
		String s = hint.getString();
		if (this.font.width(s) > maxWidth) {
			s = this.font.plainSubstrByWidth(s, Math.max(0, maxWidth - this.font.width("..."))) + "...";
		}
		gfx.drawString(this.font, s, x, y, 0xA8957B, false);
	}

	private static void drawInputWell(GuiGraphics gfx, int x, int y, int w, int h, boolean focused) {
		int border = focused ? 0xFFF2D28B : 0xFF3B2818;
		gfx.fill(x, y, x + w, y + h, border);
		gfx.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF543B24);
		// Recessed inner shadow (top/left dark umber, bottom/right warm oak)
		gfx.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFF3B2818);
		gfx.fill(x + 1, y + 1, x + 2, y + h - 1, 0xFF3B2818);
		gfx.fill(x + 2, y + h - 2, x + w - 1, y + h - 1, 0xFF7D5631);
		gfx.fill(x + w - 2, y + 2, x + w - 1, y + h - 1, 0xFF7D5631);
	}

	private void renderFramedPreview(GuiGraphics gfx, int px, int py) {
		if (previewTexture == null || previewTexW <= 0 || previewTexH <= 0) {
			return;
		}
		// Compute painting aspect box inside the 72x72 gallery frame
		float targetAspect = (float) selectedSize.width() / (float) selectedSize.height();
		int boxW;
		int boxH;
		if (targetAspect >= 1.0F) {
			boxW = PREVIEW_SIZE - 4;
			boxH = Math.max(8, Math.round(boxW / targetAspect));
		} else {
			boxH = PREVIEW_SIZE - 4;
			boxW = Math.max(8, Math.round(boxH * targetAspect));
		}
		int bx = px + (PREVIEW_SIZE - boxW) / 2;
		int by = py + (PREVIEW_SIZE - boxH) / 2;

		// Thin oak inner border + warm linen canvas background
		gfx.fill(bx - 1, by - 1, bx + boxW + 1, by + boxH + 1, 0xFF6B492A);
		gfx.fill(bx, by, bx + boxW, by + boxH, COL_LINEN);

		float[] crop = getCropRect();
		float cu0 = crop[0], cv0 = crop[1], cu1 = crop[2], cv1 = crop[3];
		float subTexW = Math.max(1.0F, previewTexW * (cu1 - cu0));
		float subTexH = Math.max(1.0F, previewTexH * (cv1 - cv0));
		float imgAspect = subTexW / subTexH;

		if (selectedFitMode == FitMode.STRETCH) {
			gfx.blit(PREVIEW_TEX_ID, bx, by, boxW, boxH,
					cu0 * previewTexW, cv0 * previewTexH, Math.max(1, Math.round(subTexW)), Math.max(1, Math.round(subTexH)),
					previewTexW, previewTexH);
		} else if (selectedFitMode == FitMode.CONTAIN) {
			int drawW;
			int drawH;
			if (imgAspect > targetAspect) {
				drawW = boxW;
				drawH = Math.max(1, Math.round(boxW / imgAspect));
			} else {
				drawH = boxH;
				drawW = Math.max(1, Math.round(boxH * imgAspect));
			}
			int dx = bx + (boxW - drawW) / 2;
			int dy = by + (boxH - drawH) / 2;
			gfx.blit(PREVIEW_TEX_ID, dx, dy, drawW, drawH,
					cu0 * previewTexW, cv0 * previewTexH, Math.max(1, Math.round(subTexW)), Math.max(1, Math.round(subTexH)),
					previewTexW, previewTexH);
		} else { // COVER: crop centered inside [cu0..cu1, cv0..cv1] preserving aspect ratio
			float u0 = cu0, u1 = cu1, v0 = cv0, v1 = cv1;
			if (imgAspect > targetAspect) {
				float keep = targetAspect / imgAspect;
				float trim = (cu1 - cu0) * (1.0F - keep) * 0.5F;
				u0 = cu0 + trim;
				u1 = cu1 - trim;
			} else {
				float keep = imgAspect / targetAspect;
				float trim = (cv1 - cv0) * (1.0F - keep) * 0.5F;
				v0 = cv0 + trim;
				v1 = cv1 - trim;
			}
			gfx.blit(PREVIEW_TEX_ID, bx, by, boxW, boxH,
					u0 * previewTexW, v0 * previewTexH,
					Math.max(1, Math.round((u1 - u0) * previewTexW)),
					Math.max(1, Math.round((v1 - v0) * previewTexH)),
					previewTexW, previewTexH);
		}

		// Subtle zoom badge when zoomed in
		if (cropZoom > 1.01F) {
			String badge = String.format("%.1fx", cropZoom);
			int bw = this.font.width(badge) + 4;
			gfx.fill(px + 2, py + 2, px + 2 + bw, py + 12, 0xCC3B2818);
			gfx.drawString(this.font, badge, px + 4, py + 3, 0xF5EFE2, false);
		}
	}

	private void drawCenteredWrappedText(GuiGraphics gfx, Component text, int x, int y, int maxWidth, int maxLines, int color) {
		List<FormattedCharSequence> lines = this.font.split(text, maxWidth);
		int count = Math.min(lines.size(), maxLines);
		for (int i = 0; i < count; i++) {
			FormattedCharSequence line = lines.get(i);
			int lw = this.font.width(line);
			gfx.drawString(this.font, line, x + (maxWidth - lw) / 2, y + i * 10, color, false);
		}
	}

	@Override
	protected void renderLabels(GuiGraphics gfx, int mouseX, int mouseY) {
		gfx.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, COL_INK, false);
		gfx.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, COL_INK, false);
		if (previewState == PreviewState.OK && previewOrigW > 0) {
			String dim = previewOrigW + "x" + previewOrigH;
			int dw = this.font.width(dim);
			gfx.drawString(this.font, dim, 240 - dw, 7, COL_INK_MUTED, false);
		}
	}

	@Override
	public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
		super.render(gfx, mouseX, mouseY, partialTick);
		if (previewState == PreviewState.OK && isOverPreview(mouseX, mouseY) && !draggingPreview) {
			gfx.renderTooltip(this.font, Component.translatable("gui.endless_paintings.crop_hint"), mouseX, mouseY);
		} else {
			this.renderTooltip(gfx, mouseX, mouseY);
		}
	}

	@Override
	public void onClose() {
		releasePreviewTexture();
		super.onClose();
	}

	private void releasePreviewTexture() {
		if (this.previewTexture != null) {
			try {
				Minecraft.getInstance().getTextureManager().release(PREVIEW_TEX_ID);
			} catch (Throwable ignored) {
			}
			try {
				this.previewTexture.close();
			} catch (Throwable ignored) {
			}
			this.previewTexture = null;
			this.previewTexW = 0;
			this.previewTexH = 0;
		}
	}

	/**
	 * Artisanal flat pixel-bevel oak button (no gradients, no web rounding, clear focus ring).
	 */
	private static final class ArtisanalButton extends AbstractButton {
		private final Runnable onPress;
		private final java.util.function.BooleanSupplier selectedSupplier;

		ArtisanalButton(int x, int y, int width, int height, Component message, Runnable onPress, java.util.function.BooleanSupplier selectedSupplier) {
			super(x, y, width, height, message);
			this.onPress = onPress;
			this.selectedSupplier = selectedSupplier;
		}

		@Override
		public void onPress() {
			this.onPress.run();
		}

		@Override
		protected void renderWidget(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
			boolean selected = selectedSupplier.getAsBoolean();
			int x = getX();
			int y = getY();
			int w = getWidth();
			int h = getHeight();

			int outline = isFocused() ? 0xFFF2D28B : 0xFF3B2818;
			int fill;
			int light;
			int dark;
			int textCol;

			if (!this.active) {
				fill = 0xFFB8A994;
				light = 0xFFC7BAA7;
				dark = 0xFF9A8B76;
				textCol = 0x7A6B5A;
			} else if (selected) {
				fill = 0xFF6B492A;
				light = 0xFF52361D;
				dark = 0xFF92683E;
				textCol = 0xF0E9DB;
			} else if (isHovered()) {
				fill = 0xFFB38656;
				light = 0xFFCDA572;
				dark = 0xFF7D5631;
				textCol = 0x3B2818;
			} else {
				fill = 0xFF9E7448;
				light = 0xFFC29866;
				dark = 0xFF6B492A;
				textCol = 0xF5EFE2;
			}

			// 1px outer outline + crisp 1px vanilla bevel
			gfx.fill(x, y, x + w, y + h, outline);
			gfx.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
			gfx.fill(x + 1, y + 1, x + w - 2, y + 2, light);
			gfx.fill(x + 1, y + 1, x + 2, y + h - 2, light);
			gfx.fill(x + 2, y + h - 2, x + w - 1, y + h - 1, dark);
			gfx.fill(x + w - 2, y + 2, x + w - 1, y + h - 1, dark);

			var font = Minecraft.getInstance().font;
			String raw = getMessage().getString();
			String txt = raw;
			if (font.width(raw) > w - 4) {
				int ellipsisW = font.width("...");
				txt = font.plainSubstrByWidth(raw, Math.max(0, w - 4 - ellipsisW)) + "...";
			}
			int tw = font.width(txt);
			gfx.drawString(font, txt, x + (w - tw) / 2, y + (h - 7) / 2, textCol, false);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput narration) {
			defaultButtonNarrationText(narration);
		}
	}
}
