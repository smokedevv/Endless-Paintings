package ua.smokedev1.endlesspaintings.client.screen;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.client.EndlessPaintingsClient;
import ua.smokedev1.endlesspaintings.client.texture.ClientImageManager;
import ua.smokedev1.endlesspaintings.data.AlbumData;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.item.AlbumItem;
import ua.smokedev1.endlesspaintings.network.payload.AlbumActionPayload;

import java.util.List;

/**
 * Atelier-styled 2-page Artist's Album screen (textures/gui/artist_album.png, 276x196).
 * Uses the exact same walnut moulding, brass clasps, parchment pages, gilded gallery frames,
 * and AtelierWidgets input wells & buttons as Easel, Copy Table, and Admin Gallery.
 */
public final class AlbumScreen extends Screen {
	private static final ResourceLocation GUI_TEX = EndlessPaintingsMod.id("textures/gui/artist_album.png");
	private static final ResourceLocation ICON_FONT = EndlessPaintingsMod.id("icons");
	private static final String ICON_AUTHOR = "\uE003";
	private static final String ICON_LOCK = "\uE007";
	private static final String ICON_DATE = "\uE008";
	private static final int BOOK_W = 276;
	private static final int BOOK_H = 196;

	private static Component icon(String glyph) {
		return Component.literal(glyph).withStyle(net.minecraft.network.chat.Style.EMPTY.withFont(ICON_FONT).withColor(0xFFFFFF));
	}

	private final InteractionHand hand;
	private int spreadIndex = 0; // 0..7 (2 paintings per spread)
	private EditBox titleBox;

	public AlbumScreen(InteractionHand hand) {
		super(Component.translatable("item.endless_paintings.artist_album"));
		this.hand = hand;
	}

	private AlbumData currentData() {
		if (minecraft == null || minecraft.player == null) return AlbumData.empty();
		ItemStack stack = minecraft.player.getItemInHand(hand);
		return AlbumItem.getData(stack);
	}

	@Override
	protected void init() {
		super.init();
		int bx = (this.width - BOOK_W) / 2;
		int by = (this.height - BOOK_H) / 2;
		AlbumData d = currentData();
		if (!d.signed()) {
			int navY = by + 175;
			this.titleBox = new EditBox(this.font, bx + 13, navY + 4, 128, 11,
					Component.translatable("gui.endless_paintings.album_title_hint"));
			this.titleBox.setMaxLength(AlbumData.MAX_TITLE_LEN);
			this.titleBox.setBordered(false);
			this.titleBox.setTextColor(0xFFFFF6E6);
			this.titleBox.setHint(Component.translatable("gui.endless_paintings.album_title_hint")
					.withStyle(net.minecraft.ChatFormatting.GRAY));
			this.titleBox.setValue(d.title());
			this.addRenderableWidget(this.titleBox);
		}
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(g, mouseX, mouseY, partialTick);
		int bx = (this.width - BOOK_W) / 2;
		int by = (this.height - BOOK_H) / 2;
		AlbumData data = currentData();
		List<PaintingData> list = data.paintings();
		int maxSpread = Math.max(0, (list.size() - 1) / 2);
		if (spreadIndex > maxSpread) spreadIndex = maxSpread;

		// Atelier PNG shell (walnut frame, brass clasps, mahogany header, twin parchment pages, gilded frames)
		g.blit(GUI_TEX, bx, by, 0, 0, BOOK_W, BOOK_H, BOOK_W, BOOK_H);

		// Mahogany header title (matches CopyTableScreen & EaselScreen)
		Component headerText;
		if (data.signed()) {
			String hdr = data.title() + (data.authorName().isEmpty() ? "" : " — " + data.authorName());
			headerText = Component.literal(hdr);
		} else {
			headerText = Component.translatable("item.endless_paintings.artist_album");
		}
		String countStr = list.size() + "/" + AlbumData.MAX_PAINTINGS;
		int countW = this.font.width(countStr);
		int maxHeaderW = Math.max(40, BOOK_W - 24 - countW);
		g.enableScissor(bx + 9, by + 4, bx + 9 + maxHeaderW, by + 18);
		g.drawString(this.font, AtelierWidgets.styled(headerText), bx + 9, by + 6, 0xFFFFF6E6, true);
		g.disableScissor();
		g.drawString(this.font, countStr, bx + BOOK_W - 9 - countW, by + 6, 0xFFE8D3A8, true);

		// Left & right gilded gallery pages (inner frames: bx+29, by+30 and bx+163, by+30, 84x84)
		renderPage(g, bx + 8, by + 20, bx + 29, by + 30, spreadIndex * 2, list, data.signed(), mouseX, mouseY);
		renderPage(g, bx + 142, by + 20, bx + 163, by + 30, spreadIndex * 2 + 1, list, data.signed(), mouseX, mouseY);

		// Bottom control bar (y = by + 175..190)
		int navY = by + 175;
		drawSmallBtn(g, bx + BOOK_W - 66, navY, 18, 15, "<", mouseX, mouseY, spreadIndex > 0, false);
		AtelierWidgets.drawFittedText(g, font, Component.literal((spreadIndex + 1) + "/" + (maxSpread + 1)),
				bx + BOOK_W - 37, navY + 7, 24, 0xFF3E2716, false);
		drawSmallBtn(g, bx + BOOK_W - 26, navY, 18, 15, ">", mouseX, mouseY, spreadIndex < maxSpread, false);

		if (!data.signed()) {
			boolean focused = this.titleBox != null && this.titleBox.isFocused();
			AtelierWidgets.drawInputWell(g, bx + 9, navY, 136, 15, focused);
			drawSmallBtn(g, bx + 149, navY, 54, 15, Component.translatable("gui.endless_paintings.sign_album").getString(),
					mouseX, mouseY, true, true);
		} else {
			Component signedBadge = Component.empty()
					.append(icon(ICON_LOCK))
					.append(Component.literal(" "))
					.append(Component.translatable("tooltip.endless_paintings.album_signed")
							.withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0x7A5628)));
			AtelierWidgets.drawFittedText(g, font, signedBadge, bx + 100, navY + 7, 180, 0xFF7A5628, false);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (minecraft == null || minecraft.player == null
				|| !minecraft.player.getItemInHand(hand).is(ua.smokedev1.endlesspaintings.registry.ModItems.ARTIST_ALBUM)) {
			onClose();
		}
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		renderAlbumTooltips(g, mouseX, mouseY);
	}

	private void renderAlbumTooltips(GuiGraphics g, int mouseX, int mouseY) {
		int bx = (this.width - BOOK_W) / 2;
		int by = (this.height - BOOK_H) / 2;
		AlbumData data = currentData();
		List<PaintingData> list = data.paintings();

		int hoveredIdx = -1;
		if (hit(mouseX, mouseY, bx + 29, by + 30, 84, 84)) {
			hoveredIdx = spreadIndex * 2;
		} else if (hit(mouseX, mouseY, bx + 163, by + 30, 84, 84)) {
			hoveredIdx = spreadIndex * 2 + 1;
		}
		if (hoveredIdx >= 0 && hoveredIdx < list.size()) {
			PaintingData p = list.get(hoveredIdx);
			List<Component> lines = new java.util.ArrayList<>();
			String title = p.title().isEmpty() ? ("#" + (hoveredIdx + 1)) : p.title();
			lines.add(Component.literal(title).withStyle(net.minecraft.ChatFormatting.GOLD));
			if (!p.authorName().isEmpty()) {
				lines.add(Component.translatable("tooltip.endless_paintings.album_by", p.authorName())
						.withStyle(net.minecraft.ChatFormatting.GRAY));
			}
			lines.add(Component.literal(p.widthBlocks() + "×" + p.heightBlocks() + " • "
							+ p.effectivePixelWidth() + "×" + p.effectivePixelHeight() + " px")
					.withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
			if (p.createdAtEpochSec() > 0L) {
				String dateStr = java.time.Instant.ofEpochSecond(p.createdAtEpochSec())
						.atZone(java.time.ZoneId.systemDefault())
						.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"));
				lines.add(Component.literal(dateStr).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
			}
			AtelierWidgets.renderTooltip(g, this.font, lines, mouseX, mouseY, this.width, this.height);
		}
	}

	private void renderPage(GuiGraphics g, int pageX, int pageY, int imgX, int imgY,
							int idx, List<PaintingData> list, boolean signed, int mx, int my) {
		int pw = 126;
		int imgS = 84;
		if (idx >= list.size()) {
			AtelierWidgets.drawFittedText(g, font, Component.translatable("gui.endless_paintings.album_empty_page"),
					imgX + imgS / 2, imgY + imgS / 2, imgS - 6, 0xFF9E8A72, false);
			return;
		}
		PaintingData p = list.get(idx);
		ClientImageManager.ResolvedTexture tex = EndlessPaintingsClient.getImageManager().resolveForRender(p.hash());
		int tw = Math.max(1, tex.width());
		int th = Math.max(1, tex.height());
		float u0 = p.cropU0() * tw;
		float v0 = p.cropV0() * th;
		int rw = Math.max(1, Math.round((p.cropU1() - p.cropU0()) * tw));
		int rh = Math.max(1, Math.round((p.cropV1() - p.cropV0()) * th));
		g.blit(tex.location(), imgX, imgY, imgS, imgS, u0, v0, rw, rh, tw, th);

		String name = p.title().isEmpty() ? ("#" + (idx + 1)) : p.title();
		AtelierWidgets.drawFittedText(g, font, Component.literal(name), pageX + pw / 2, pageY + 105, pw - 10, 0xFF3A2414, false);

		int metaY = pageY + 115;
		if (!p.authorName().isEmpty()) {
			Component authorLine = Component.empty()
					.append(icon(ICON_AUTHOR))
					.append(Component.literal(" "))
					.append(Component.literal(p.authorName())
							.withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0x6B533B)));
			AtelierWidgets.drawFittedText(g, font, authorLine, pageX + pw / 2, metaY, pw - 10, 0xFF6B533B, false);
			metaY += 10;
		}
		if (p.createdAtEpochSec() > 0L) {
			String dateStr = java.time.Instant.ofEpochSecond(p.createdAtEpochSec())
					.atZone(java.time.ZoneId.systemDefault())
					.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"));
			Component dateLine = Component.empty()
					.append(icon(ICON_DATE))
					.append(Component.literal(" "))
					.append(Component.literal(dateStr)
							.withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(0x8C765C)));
			AtelierWidgets.drawFittedText(g, font, dateLine, pageX + pw / 2, metaY, pw - 10, 0xFF8C765C, false);
		}

		if (!signed) {
			drawSmallBtn(g, pageX + 38, pageY + 130, 50, 13, Component.translatable("gui.endless_paintings.album_take").getString(),
					mx, my, true, false);
		}
	}

	private void drawSmallBtn(GuiGraphics g, int bx, int by, int bw, int bh, String text, int mx, int my, boolean enabled, boolean primary) {
		boolean hov = enabled && mx >= bx && mx < bx + bw && my >= by && my < by + bh;
		AtelierWidgets.Style st;
		if (!enabled) {
			st = AtelierWidgets.Style.DISABLED;
		} else if (primary) {
			st = hov ? AtelierWidgets.Style.PRIMARY_HOVER : AtelierWidgets.Style.PRIMARY;
		} else {
			st = hov ? AtelierWidgets.Style.PARCHMENT_HOVER : AtelierWidgets.Style.PARCHMENT;
		}
		AtelierWidgets.drawButton(g, bx, by, bw, bh, st);
		AtelierWidgets.drawFittedText(g, font, Component.literal(text), bx + bw / 2, by + bh / 2, bw - 4, st.textColor, st.textShadow);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0) {
			int bx = (this.width - BOOK_W) / 2;
			int by = (this.height - BOOK_H) / 2;
			int navY = by + 175;
			AlbumData data = currentData();
			int maxSpread = Math.max(0, (data.paintings().size() - 1) / 2);

			if (hit(mouseX, mouseY, bx + BOOK_W - 66, navY, 18, 15) && spreadIndex > 0) {
				spreadIndex--;
				return true;
			}
			if (hit(mouseX, mouseY, bx + BOOK_W - 26, navY, 18, 15) && spreadIndex < maxSpread) {
				spreadIndex++;
				return true;
			}
			if (!data.signed()) {
				if (hit(mouseX, mouseY, bx + 149, navY, 54, 15)) {
					String t = titleBox != null ? titleBox.getValue().trim() : "";
					ClientPlayNetworking.send(new AlbumActionPayload((byte) hand.ordinal(), AlbumActionPayload.ACTION_SIGN, -1, t));
					onClose();
					return true;
				}
				int leftIdx = spreadIndex * 2;
				if (leftIdx < data.paintings().size() && hit(mouseX, mouseY, bx + 8 + 38, by + 20 + 130, 50, 13)) {
					ClientPlayNetworking.send(new AlbumActionPayload((byte) hand.ordinal(), AlbumActionPayload.ACTION_EXTRACT, leftIdx, ""));
					return true;
				}
				int rightIdx = spreadIndex * 2 + 1;
				if (rightIdx < data.paintings().size() && hit(mouseX, mouseY, bx + 142 + 38, by + 20 + 130, 50, 13)) {
					ClientPlayNetworking.send(new AlbumActionPayload((byte) hand.ordinal(), AlbumActionPayload.ACTION_EXTRACT, rightIdx, ""));
					return true;
				}
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private static boolean hit(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}
}
