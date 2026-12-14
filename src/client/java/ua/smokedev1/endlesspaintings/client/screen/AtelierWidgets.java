package ua.smokedev1.endlesspaintings.client.screen;

import net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import ua.smokedev1.endlesspaintings.item.PaletteTooltipData;
import ua.smokedev1.endlesspaintings.item.PaintingTooltipData;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Shared Create x Antique Gallery UI drawing primitives so every button, tool tile,
 * docked side wing, tooltip, layer tab, and input well matches the sculpted parchment
 * & antique-brass GUI seamlessly.
 */
public final class AtelierWidgets {
	public static Component styled(Component text) {
		return text;
	}

	public static Component styled(String text) {
		return Component.literal(text);
	}

	public enum Style {
		PARCHMENT(0xFF8C6B48, 0xFFFFF8E8, 0xFFF2E6CE, 0xFFD8C4A2, 0xFFB89E7A, 0xFF3A2414, false),
		PARCHMENT_HOVER(0xFFC89B42, 0xFFFFFCF2, 0xFFFAF0DA, 0xFFE5D1AA, 0xFFC5A878, 0xFF28160A, false),
		GOLD_ACTIVE(0xFF6E4A18, 0xFFFFF1BA, 0xFFF2D47E, 0xFFC8973A, 0xFF9C7024, 0xFF28160A, false),
		DISABLED(0xFF9E8B72, 0xFFE0D4BE, 0xFFD4C6AE, 0xFFC5B59B, 0xFFB2A086, 0xFF7D6B56, false),
		HIDDEN_LAYER(0xFF8A7760, 0xFFD0C1AA, 0xFFC0B098, 0xFFAE9C82, 0xFF98866C, 0xFF6B5A48, false),
		HEADER(0xFFC49A48, 0xFF9C7246, 0xFF7E5630, 0xFF5A3B1E, 0xFF422A14, 0xFFFFF6E6, true),
		HEADER_HOVER(0xFFF0CB72, 0xFFB88856, 0xFF96683C, 0xFF6D4824, 0xFF4E3218, 0xFFFFFFFF, true),
		PRIMARY(0xFFD2A64C, 0xFF6EA678, 0xFF4B8256, 0xFF2F5B38, 0xFF214228, 0xFFFFFBF2, true),
		PRIMARY_HOVER(0xFFF2CC74, 0xFF82BA8C, 0xFF599664, 0xFF3A6D44, 0xFF284F30, 0xFFFFFFFF, true),
		DANGER(0xFF6E2620, 0xFFB8544A, 0xFF983830, 0xFF70241E, 0xFF521814, 0xFFFFF8F2, true),
		DANGER_HOVER(0xFFE6988C, 0xFFD0685E, 0xFFB0443A, 0xFF862C24, 0xFF621E18, 0xFFFFFFFF, true);

		public final int border;
		public final int topHi;
		public final int gradTop;
		public final int gradBot;
		public final int botShade;
		public final int textColor;
		public final boolean textShadow;

		Style(int border, int topHi, int gradTop, int gradBot, int botShade, int textColor, boolean textShadow) {
			this.border = border;
			this.topHi = topHi;
			this.gradTop = gradTop;
			this.gradBot = gradBot;
			this.botShade = botShade;
			this.textColor = textColor;
			this.textShadow = textShadow;
		}
	}

	private AtelierWidgets() {
	}

	/**
	 * Renders a chamfered, softly shaded sculpted button with vertical gradient and crisp bevel.
	 */
	public static void drawButton(GuiGraphics g, int x, int y, int w, int h, Style s) {
		if (w < 4 || h < 4) return;
		// Subtle 1px drop shadow beneath button
		g.fill(x + 1, y + h, x + w - 1, y + h + 1, 0x2A2A1A0E);

		// Chamfered 1px outer border (corners left open so it feels soft & rounded)
		g.fill(x + 1, y, x + w - 1, y + 1, s.border);
		g.fill(x + 1, y + h - 1, x + w - 1, y + h, s.border);
		g.fill(x, y + 1, x + 1, y + h - 1, s.border);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, s.border);

		// Smooth vertical gradient interior
		g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, s.gradTop, s.gradBot);

		// Crisp inner top catchlight & bottom bevel
		g.fill(x + 1, y + 1, x + w - 1, y + 2, s.topHi);
		if (h > 5) {
			g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, s.botShade);
		}
	}

	/**
	 * Renders a recessed parchment input well with inner top shadow and antique-gold focus ring.
	 */
	public static void drawInputWell(GuiGraphics g, int x, int y, int w, int h, boolean focused) {
		int border = focused ? 0xFFD4A446 : 0xFF7D5D3E;
		g.fill(x + 1, y, x + w - 1, y + 1, border);
		g.fill(x + 1, y + h - 1, x + w - 1, y + h, focused ? 0xFFD4A446 : 0xFFF2E6CE);
		g.fill(x, y + 1, x + 1, y + h - 1, border);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, focused ? 0xFFD4A446 : 0xFFE6D6B8);
		g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF432E1E, 0xFF543B27);
		g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFF2E1E12);
	}

	/**
	 * Renders a matching recessed parchment tray card (used inside panels).
	 */
	public static void drawTrayPanel(GuiGraphics g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + 1, 0xFF927C60);
		g.fill(x, y, x + 1, y + h, 0xFF927C60);
		g.fill(x, y + h - 1, x + w, y + h, 0xFFF2E8D6);
		g.fill(x + w - 1, y, x + w, y + h, 0xFFF2E8D6);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFD2C2A8);
		// Corner brass pins
		g.fill(x + 2, y + 2, x + 3, y + 3, 0xFFC09844);
		g.fill(x + w - 3, y + 2, x + w - 2, y + 3, 0xFFC09844);
		g.fill(x + 2, y + h - 3, x + 3, y + h - 2, 0xFFC09844);
		g.fill(x + w - 3, y + h - 3, x + w - 2, y + h - 2, 0xFFC09844);
	}

	/**
	 * Renders a walnut-framed slide-out side wing meant to dock flush against the left wall of the Easel GUI.
	 * Draw BEFORE the main Easel GUI texture so its right edge tucks seamlessly underneath the Easel's walnut frame.
	 */
	public static void drawLeftDockedWing(GuiGraphics g, int x, int y, int w, int h) {
		int outDark = 0xFF20140E;
		int woodHi = 0xFFB0804E;
		int woodMid = 0xFF82562E;
		int woodDark = 0xFF5A391C;
		int brassHi = 0xFFF2D078;
		int brassMid = 0xFFC49A42;
		int brassDark = 0xFF7A581E;

		// Soft exterior drop shadow below & left
		g.fill(x + 1, y + h, x + w, y + h + 1, 0x3A140B06);

		// Outer 1px espresso outline (top, bottom, left — right edge flows under the Easel frame)
		g.fill(x + 1, y, x + w, y + 1, outDark);
		g.fill(x + 1, y + h - 1, x + w, y + h, outDark);
		g.fill(x, y + 1, x + 1, y + h - 1, outDark);

		// 3px carved walnut moulding (top, bottom, left)
		g.fill(x + 1, y + 1, x + w, y + 4, woodMid);
		g.fill(x + 1, y + h - 4, x + w, y + h - 1, woodMid);
		g.fill(x + 1, y + 1, x + 4, y + h - 1, woodMid);

		// Sculpted wood bevel ridges
		g.fill(x + 2, y + 1, x + w, y + 2, woodHi);
		g.fill(x + 1, y + 2, x + 2, y + h - 2, woodHi);
		g.fill(x + 3, y + 3, x + w, y + 4, woodDark);
		g.fill(x + 3, y + 3, x + 4, y + h - 3, woodDark);
		g.fill(x + 2, y + h - 2, x + w, y + h - 1, woodDark);

		// Subtle wood grain ticks along left edge to match easel_studio.png
		for (int gy = y + 8; gy < y + h - 8; gy += 6) {
			g.fill(x + 2, gy, x + 3, gy + 2, woodDark);
		}

		// Antique-gold corner brackets on top-left and bottom-left corners
		g.fill(x + 1, y + 1, x + 5, y + 2, brassHi);
		g.fill(x + 1, y + 1, x + 2, y + 5, brassHi);
		g.fill(x + 2, y + 2, x + 4, y + 4, brassMid);
		g.fill(x + 3, y + 3, x + 4, y + 4, brassDark);

		g.fill(x + 1, y + h - 5, x + 2, y + h - 1, brassHi);
		g.fill(x + 1, y + h - 2, x + 5, y + h - 1, brassDark);
		g.fill(x + 2, y + h - 4, x + 4, y + h - 2, brassMid);

		// Warm parchment recessed interior (tucks smoothly behind Easel frame on the right)
		g.fillGradient(x + 4, y + 4, x + w, y + h - 4, 0xFFE6D9C2, 0xFFD9C7AA);
		g.fill(x + 4, y + 4, x + w, y + 5, 0xFFA68F70);
		g.fill(x + 4, y + 4, x + 5, y + h - 4, 0xFFA68F70);
		g.fill(x + 4, y + h - 5, x + w, y + h - 4, 0xFFF4EAD8);
	}

	/**
	 * Draws two antique-brass hinge clasps straddling the seam between a left-docked wing and the Easel frame.
	 * Call AFTER blitting the main Easel GUI texture.
	 */
	public static void drawLeftDockHinges(GuiGraphics g, int seamX, int oy, int oh) {
		int[] ys = {oy + 10, oy + oh - 15};
		for (int hy : ys) {
			// Dark outline + gilded brass strap straddling seamX-2..seamX+2
			g.fill(seamX - 2, hy, seamX + 3, hy + 5, 0xFF20140E);
			g.fill(seamX - 1, hy + 1, seamX + 2, hy + 2, 0xFFF2D078);
			g.fill(seamX - 1, hy + 2, seamX + 2, hy + 3, 0xFFC49A42);
			g.fill(seamX - 1, hy + 3, seamX + 2, hy + 4, 0xFF8C6424);
			// Center brass pin rivet
			g.fill(seamX, hy + 2, seamX + 1, hy + 3, 0xFF20140E);
		}
	}

	/**
	 * Renders a single-line custom Atelier walnut-and-gold tooltip.
	 */
	public static void renderTooltip(GuiGraphics g, Font font, Component line, int mouseX, int mouseY, int screenW, int screenH) {
		renderTooltip(g, font, List.of(line), Optional.empty(), mouseX, mouseY, screenW, screenH);
	}

	/**
	 * Renders a multi-line custom Atelier walnut-and-gold tooltip.
	 */
	public static void renderTooltip(GuiGraphics g, Font font, List<Component> lines, int mouseX, int mouseY, int screenW, int screenH) {
		renderTooltip(g, font, lines, Optional.empty(), mouseX, mouseY, screenW, screenH);
	}

	/**
	 * Renders an ItemStack's full tooltip (including custom Painting/Palette image previews) in Atelier walnut-and-gold style.
	 */
	public static void renderItemTooltip(GuiGraphics g, Font font, ItemStack stack, int mouseX, int mouseY, int screenW, int screenH) {
		if (stack.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		List<Component> lines = Screen.getTooltipFromItem(mc, stack);
		renderTooltip(g, font, lines, stack.getTooltipImage(), mouseX, mouseY, screenW, screenH);
	}

	/**
	 * Renders a sculpted Atelier dark-walnut & antique-gold tooltip with optional {@link TooltipComponent} preview.
	 */
	public static void renderTooltip(GuiGraphics g, Font font, List<Component> lines, Optional<TooltipComponent> image,
									 int mouseX, int mouseY, int screenW, int screenH) {
		List<ClientTooltipComponent> components = new ArrayList<>(lines.size() + 1);
		for (Component line : lines) {
			components.add(ClientTooltipComponent.create(line.getVisualOrderText()));
		}
		if (image.isPresent()) {
			ClientTooltipComponent imgComp = resolveClientTooltipComponent(image.get());
			if (imgComp != null) {
				components.add(Math.min(1, components.size()), imgComp);
			}
		}
		renderClientTooltip(g, font, components, mouseX, mouseY, screenW, screenH);
	}

	private static ClientTooltipComponent resolveClientTooltipComponent(TooltipComponent data) {
		if (data instanceof PaintingTooltipData ptd) return new ClientPaintingTooltip(ptd);
		if (data instanceof PaletteTooltipData pal) return new ClientPaletteTooltip(pal);
		ClientTooltipComponent fromFabric = TooltipComponentCallback.EVENT.invoker().getComponent(data);
		if (fromFabric != null) return fromFabric;
		try {
			return ClientTooltipComponent.create(data);
		} catch (IllegalArgumentException ignored) {
			return null;
		}
	}

	private static void renderClientTooltip(GuiGraphics g, Font font, List<ClientTooltipComponent> components,
											int mouseX, int mouseY, int screenW, int screenH) {
		if (components.isEmpty()) return;

		int contentW = 0;
		int contentH = components.size() == 1 ? -2 : 0;
		for (ClientTooltipComponent comp : components) {
			int cw = comp.getWidth(font);
			if (cw > contentW) contentW = cw;
			contentH += comp.getHeight();
		}
		contentW = Math.max(8, contentW);
		contentH = Math.max(8, contentH);

		int tx = mouseX + 12;
		int ty = mouseY - 12;
		if (tx + contentW + 7 > screenW) {
			tx = mouseX - 12 - contentW;
		}
		tx = Mth.clamp(tx, 6, Math.max(6, screenW - contentW - 7));
		ty = Mth.clamp(ty, 6, Math.max(6, screenH - contentH - 7));

		g.pose().pushPose();
		g.pose().translate(0.0F, 0.0F, 400.0F);

		renderTooltipBackground(g, tx, ty, contentW, contentH, 0);

		g.flush();

		// 6. Render text lines
		int curY = ty;
		for (int i = 0; i < components.size(); i++) {
			ClientTooltipComponent comp = components.get(i);
			comp.renderText(font, tx, curY, g.pose().last().pose(), g.bufferSource());
			curY += comp.getHeight() + (i == 0 ? 2 : 0);
		}
		g.flush();

		// 7. Render embedded tooltip images (e.g. Painting preview, Palette grid, Bundle contents)
		curY = ty;
		for (int i = 0; i < components.size(); i++) {
			ClientTooltipComponent comp = components.get(i);
			comp.renderImage(font, tx, curY, g);
			curY += comp.getHeight() + (i == 0 ? 2 : 0);
		}

		g.pose().popPose();
	}

	/**
	 * Shared sculpted dark-walnut & antique-gold tooltip plaque background, used both by
	 * {@link #renderClientTooltip} and by {@code TooltipRenderUtilMixin} for all mod items everywhere.
	 */
	public static void renderTooltipBackground(GuiGraphics g, int tx, int ty, int contentW, int contentH, int z) {
		renderTooltipBackgroundAlpha(g, tx, ty, contentW, contentH, z, 255);
	}

	/**
	 * Alpha-faded variant of the Atelier tooltip plaque used for HUD actionbar callouts.
	 */
	public static void renderTooltipBackgroundAlpha(GuiGraphics g, int tx, int ty, int contentW, int contentH, int z, int alpha) {
		if (alpha <= 0) return;
		// 1. Soft walnut drop shadow
		g.fill(tx - 3, ty - 2, tx + contentW + 5, ty + contentH + 5, z, scaleAlpha(0x4C0D0704, alpha));

		// 2. Chamfered espresso outer outline (corners left open for a tailored antique plaque look)
		int outer = scaleAlpha(0xF5120A05, alpha);
		g.fill(tx - 3, ty - 4, tx + contentW + 3, ty - 3, z, outer);
		g.fill(tx - 3, ty + contentH + 3, tx + contentW + 3, ty + contentH + 4, z, outer);
		g.fill(tx - 4, ty - 3, tx - 3, ty + contentH + 3, z, outer);
		g.fill(tx + contentW + 3, ty - 3, tx + contentW + 4, ty + contentH + 3, z, outer);

		// 3. Rich dark-walnut gradient backdrop
		g.fillGradient(tx - 3, ty - 3, tx + contentW + 3, ty + contentH + 3, z,
				scaleAlpha(0xF52C1B11, alpha), scaleAlpha(0xF5190F09, alpha));

		// 4. Antique-gold inner border frame
		int goldTop = scaleAlpha(0xFFE2B65A, alpha);
		int goldBot = scaleAlpha(0xFF8C6224, alpha);
		g.fill(tx - 2, ty - 3, tx + contentW + 2, ty - 2, z, goldTop);
		g.fill(tx - 2, ty + contentH + 2, tx + contentW + 2, ty + contentH + 3, z, goldBot);
		g.fillGradient(tx - 3, ty - 2, tx - 2, ty + contentH + 2, z, goldTop, goldBot);
		g.fillGradient(tx + contentW + 2, ty - 2, tx + contentW + 3, ty + contentH + 2, z, goldTop, goldBot);

		// 5. Subtle warm parchment catchlight inside top border + gleaming brass corner rivets
		g.fill(tx - 1, ty - 2, tx + contentW + 1, ty - 1, z, scaleAlpha(0x24FFF0C4, alpha));
		int rivet = scaleAlpha(0xFFF8E49E, alpha);
		g.fill(tx - 2, ty - 2, tx - 1, ty - 1, z, rivet);
		g.fill(tx + contentW + 1, ty - 2, tx + contentW + 2, ty - 1, z, rivet);
		g.fill(tx - 2, ty + contentH + 1, tx - 1, ty + contentH + 2, z, rivet);
		g.fill(tx + contentW + 1, ty + contentH + 1, tx + contentW + 2, ty + contentH + 2, z, rivet);
	}

	private static int scaleAlpha(int argb, int alpha) {
		int a = ((argb >>> 24) * Mth.clamp(alpha, 0, 255)) / 255;
		return (a << 24) | (argb & 0x00FFFFFF);
	}

	/** Returns true when an actionbar message originates from Endless Paintings. */
	public static boolean isModActionbarMessage(Component message) {
		return findModTranslationKey(message) != null;
	}

	private static String findModTranslationKey(Component comp) {
		if (comp == null) return null;
		if (comp.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc) {
			String k = tc.getKey();
			if (k.startsWith("message.endless_paintings.") || k.startsWith("error.endless_paintings.")) {
				return k;
			}
		}
		for (Component sib : comp.getSiblings()) {
			String found = findModTranslationKey(sib);
			if (found != null) return found;
		}
		return null;
	}

	/**
	 * Renders an Endless Paintings HUD actionbar message inside a sculpted Atelier walnut-and-gold callout
	 * with a matching pixel-art icon glyph and smooth fade-out.
	 */
	public static void renderActionbarCallout(GuiGraphics g, Font font, Component rawMessage, int alpha) {
		String key = findModTranslationKey(rawMessage);
		String glyph = iconForActionbarKey(key);
		int defaultTextColor = colorForActionbarKey(key);

		Component textPart = rawMessage.getStyle().getColor() != null
				? rawMessage
				: rawMessage.copy().withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(defaultTextColor));
		Component display;
		if (glyph != null) {
			Component iconComp = Component.literal(glyph).withStyle(
					net.minecraft.network.chat.Style.EMPTY
							.withFont(ua.smokedev1.endlesspaintings.EndlessPaintingsMod.id("icons"))
							.withColor(0xFFFFFF));
			display = Component.empty().append(iconComp).append(Component.literal(" ")).append(textPart);
		} else {
			display = textPart;
		}

		int textW = font.width(display);
		int padX = 5;
		int padY = 2;
		int contentW = textW + padX * 2;
		int contentH = 9 + padY * 2;

		int cx = g.guiWidth() / 2;
		int cy = g.guiHeight() - 68;
		int maxAllowedW = Math.max(80, g.guiWidth() - 24);
		float scale = contentW > maxAllowedW ? Math.max(0.72F, (float) maxAllowedW / (float) contentW) : 1.0F;

		g.pose().pushPose();
		g.pose().translate(cx, cy, 0.0F);
		if (scale < 0.999F) {
			g.pose().scale(scale, scale, 1.0F);
		}

		int tx = -contentW / 2;
		int ty = -contentH / 2;
		renderTooltipBackgroundAlpha(g, tx, ty, contentW, contentH, 0, alpha);
		int textArgb = (Mth.clamp(alpha, 0, 255) << 24) | 0xFFFFFF;
		g.drawString(font, display, tx + padX, ty + padY + 1, textArgb, true);
		g.pose().popPose();
	}

	private static String iconForActionbarKey(String key) {
		if (key == null) return null;
		if (key.contains("shears")) return "\uE00C";
		if (key.contains("locked") || key.contains("private") || key.contains("no_permission")) return "\uE007";
		if (key.contains("palette")) return "\uE006";
		if (key.contains("rope")) return "\uE005";
		if (key.contains("disk_full") || key.contains("player_not_found")) return "\uE003";
		return "\uE004";
	}

	private static int colorForActionbarKey(String key) {
		if (key == null) return 0xFFF6E6;
		if (key.startsWith("error.") || key.contains("too_far") || key.contains("limit")
				|| key.contains("locked") || key.contains("private") || key.contains("not_found")) {
			return 0xFFB8A8;
		}
		if (key.contains("shears")) return 0xF6DFA0;
		return 0xFFF6E6;
	}

	/**
	 * Draws crisp centered text, automatically scaling slightly down only if wider than maxWidth.
	 */
	public static void drawFittedText(GuiGraphics g, Font font, Component text, int centerX, int centerY, int maxWidth, int color, boolean shadow) {
		Component styled = styled(text);
		int tw = font.width(styled);
		if (tw <= maxWidth || maxWidth <= 8) {
			g.drawString(font, styled, centerX - tw / 2, centerY - 4, color, shadow);
			return;
		}
		float scale = Math.max(0.72F, (float) maxWidth / (float) tw);
		g.pose().pushPose();
		g.pose().translate(centerX, centerY, 0.0F);
		g.pose().scale(scale, scale, 1.0F);
		g.drawString(font, styled, -tw / 2, -4, color, shadow);
		g.pose().popPose();
	}
}
