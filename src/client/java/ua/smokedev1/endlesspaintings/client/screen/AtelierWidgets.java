package ua.smokedev1.endlesspaintings.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Shared Create x Antique Gallery UI drawing primitives so every button, tool tile,
 * layer tab, and input well matches the sculpted parchment & antique-brass GUI seamlessly.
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
	 * Renders a matching recessed parchment tray card (used for the bottom-right Pro Studio panel).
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
