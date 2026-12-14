package ua.smokedev1.endlesspaintings.client.screen;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import ua.smokedev1.endlesspaintings.item.PaintingFrameItem;
import ua.smokedev1.endlesspaintings.registry.ModItems;

import java.util.ArrayList;
import java.util.List;

/**
 * Create-style expandable [Shift] item descriptions with warm amber body text,
 * bright cream highlights (_text_), silver section headers, and clean word wrapping.
 */
public final class ItemDescriptionTooltips {
	private static final int COLOR_DARK_GRAY = 0x545454;
	private static final int COLOR_SHIFT_IDLE = 0xAAAAAA;
	private static final int COLOR_SHIFT_HELD = 0xFFFFFF;
	private static final int COLOR_HEADER = 0xB8B8B8;
	private static final int COLOR_BODY = 0xC9975B;
	private static final int COLOR_HIGHLIGHT = 0xF2D488;
	private static final int WRAP_LIMIT = 38;
	private static final net.minecraft.resources.ResourceLocation ICON_FONT =
			ua.smokedev1.endlesspaintings.EndlessPaintingsMod.id("icons");

	private static final String ICON_ORIGINAL = "\uE001";
	private static final String ICON_COPY = "\uE002";
	private static final String ICON_QUILL = "\uE003";
	private static final String ICON_CANVAS = "\uE004";
	private static final String ICON_FRAME = "\uE005";
	private static final String ICON_PALETTE = "\uE006";
	private static final String ICON_LOCK = "\uE007";
	private static final String ICON_DESK = "\uE008";
	private static final String ICON_LAMP = "\uE009";
	private static final String ICON_BUCKET = "\uE00A";
	private static final String ICON_DROP = "\uE00B";
	private static final String ICON_SHEARS = "\uE00C";

	private record Section(String iconGlyph, String headerKey, String bodyKey) {
	}

	private ItemDescriptionTooltips() {
	}

	public static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
			AtelierTooltipContext.onItemTooltipLinesBuilt(stack);
			if (lines.isEmpty()) {
				return;
			}
			// Custom Painting: show Create-style "Hold [Shift] for Preview" prompt right under the name
			if (stack.is(ModItems.CUSTOM_PAINTING)) {
				var data = stack.get(ua.smokedev1.endlesspaintings.registry.ModDataComponents.PAINTING_DATA);
				if (data != null && data.hasValidHash()) {
					int insertAt = Math.min(1, lines.size());
					lines.add(insertAt, buildHoldShiftLine(Screen.hasShiftDown(), "tooltip.endless_paintings.hold_shift_preview_suffix"));
				}
				return;
			}

			List<Section> sections = sectionsFor(stack);
			if (sections == null) {
				return;
			}
			boolean shiftHeld = Screen.hasShiftDown();
			List<Component> extra = new ArrayList<>();
			extra.add(buildHoldShiftLine(shiftHeld, "tooltip.endless_paintings.hold_shift_suffix"));

			if (shiftHeld) {
				extra.add(Component.empty());
				for (Section sec : sections) {
					String header = I18n.get(sec.headerKey());
					extra.add(Component.empty()
							.append(Component.literal(sec.iconGlyph())
									.withStyle(Style.EMPTY.withFont(ICON_FONT).withColor(0xFFFFFF)))
							.append(Component.literal(" " + header)
									.withStyle(Style.EMPTY.withFont(Style.DEFAULT_FONT).withColor(COLOR_HEADER))));
					String body = I18n.get(sec.bodyKey());
					extra.addAll(wrapStyledText(body));
				}
			}

			int insertAt = Math.min(1, lines.size());
			lines.addAll(insertAt, extra);
		});
	}

	private static Component buildHoldShiftLine(boolean shiftHeld, String suffixKey) {
		String prefix = I18n.get("tooltip.endless_paintings.hold_shift_prefix");
		String key = I18n.get("tooltip.endless_paintings.hold_shift_key");
		String suffix = I18n.get(suffixKey);
		Style dark = Style.EMPTY.withColor(COLOR_DARK_GRAY);
		Style keyStyle = Style.EMPTY.withColor(shiftHeld ? COLOR_SHIFT_HELD : COLOR_SHIFT_IDLE);
		return Component.literal(prefix).withStyle(dark)
				.append(Component.literal("[").withStyle(dark))
				.append(Component.literal(key).withStyle(keyStyle))
				.append(Component.literal("]").withStyle(dark))
				.append(Component.literal(suffix).withStyle(dark));
	}

	private static List<Section> sectionsFor(ItemStack stack) {
		Item item = stack.getItem();
		if (item == ModItems.EASEL) {
			return List.of(
					new Section(ICON_PALETTE, "tooltip.endless_paintings.easel.h1", "tooltip.endless_paintings.easel.b1"),
					new Section(ICON_LOCK, "tooltip.endless_paintings.easel.h2", "tooltip.endless_paintings.easel.b2")
			);
		}
		if (item == ModItems.COPY_TABLE) {
			return List.of(
					new Section(ICON_COPY, "tooltip.endless_paintings.copy_table.h1", "tooltip.endless_paintings.copy_table.b1"),
					new Section(ICON_ORIGINAL, "tooltip.endless_paintings.copy_table.h2", "tooltip.endless_paintings.copy_table.b2")
			);
		}
		if (item == ModItems.VELVET_STANCHION) {
			return List.of(
					new Section(ICON_FRAME, "tooltip.endless_paintings.velvet_stanchion.h1", "tooltip.endless_paintings.velvet_stanchion.b1"),
					new Section(ICON_LOCK, "tooltip.endless_paintings.velvet_stanchion.h2", "tooltip.endless_paintings.velvet_stanchion.b2"),
					new Section(ICON_PALETTE, "tooltip.endless_paintings.velvet_stanchion.h3", "tooltip.endless_paintings.velvet_stanchion.b3")
			);
		}
		if (item == ModItems.ARTIST_ALBUM) {
			return List.of(
					new Section(ICON_QUILL, "tooltip.endless_paintings.artist_album.h1", "tooltip.endless_paintings.artist_album.b1"),
					new Section(ICON_ORIGINAL, "tooltip.endless_paintings.artist_album.h2", "tooltip.endless_paintings.artist_album.b2")
			);
		}
		if (item == ModItems.ARTIST_PALETTE) {
			return List.of(
					new Section(ICON_PALETTE, "tooltip.endless_paintings.artist_palette.h1", "tooltip.endless_paintings.artist_palette.b1"),
					new Section(ICON_COPY, "tooltip.endless_paintings.artist_palette.h2", "tooltip.endless_paintings.artist_palette.b2")
			);
		}
		if (item == ModItems.DESK_FRAME) {
			return List.of(
					new Section(ICON_DESK, "tooltip.endless_paintings.desk_frame.h1", "tooltip.endless_paintings.desk_frame.b1"),
					new Section(ICON_SHEARS, "tooltip.endless_paintings.desk_frame.h2", "tooltip.endless_paintings.desk_frame.b2")
			);
		}
		if (item == ModItems.GALLERY_LAMP) {
			return List.of(
					new Section(ICON_LAMP, "tooltip.endless_paintings.gallery_lamp.h1", "tooltip.endless_paintings.gallery_lamp.b1"),
					new Section(ICON_LAMP, "tooltip.endless_paintings.gallery_lamp.h2", "tooltip.endless_paintings.gallery_lamp.b2")
			);
		}
		if (item == ModItems.BLANK_CANVAS) {
			return List.of(
					new Section(ICON_CANVAS, "tooltip.endless_paintings.blank_canvas.h1", "tooltip.endless_paintings.blank_canvas.b1")
			);
		}
		if (item == ModItems.PAINT_BUCKET) {
			return List.of(
					new Section(ICON_BUCKET, "tooltip.endless_paintings.paint_bucket.h1", "tooltip.endless_paintings.paint_bucket.b1"),
					new Section(ICON_PALETTE, "tooltip.endless_paintings.paint_bucket.h2", "tooltip.endless_paintings.paint_bucket.b2")
			);
		}
		if (item == ModItems.EASEL_PAINT) {
			String body2Key = ua.smokedev1.endlesspaintings.client.EndlessPaintingsClient.isRefundPaintOnUndoEnabled()
					? "tooltip.endless_paintings.easel_paint.b2"
					: "tooltip.endless_paintings.easel_paint.b2_no_refund";
			return List.of(
					new Section(ICON_DROP, "tooltip.endless_paintings.easel_paint.h1", "tooltip.endless_paintings.easel_paint.b1"),
					new Section(ICON_BUCKET, "tooltip.endless_paintings.easel_paint.h2", body2Key)
			);
		}
		if (item instanceof PaintingFrameItem) {
			return List.of(
					new Section(ICON_FRAME, "tooltip.endless_paintings.frame.h1", "tooltip.endless_paintings.frame.b1"),
					new Section(ICON_SHEARS, "tooltip.endless_paintings.frame.h2", "tooltip.endless_paintings.frame.b2")
			);
		}
		if (item == ModItems.UNFINISHED_PAINTING) {
			return List.of(
					new Section(ICON_QUILL, "tooltip.endless_paintings.unfinished.h1", "tooltip.endless_paintings.unfinished.b1")
			);
		}
		return null;
	}

	/**
	 * Parses inline `_highlighted_` spans and wraps them cleanly at WRAP_LIMIT characters per line,
	 * preserving exact spacing so punctuation immediately following `_highlighted_` stays glued to its word.
	 */
	private static List<Component> wrapStyledText(String raw) {
		record Part(String text, boolean highlighted) {
		}
		// Split by spaces into whole words (each word may contain multiple styled parts, e.g. "_word_," -> [word(hl), ,(norm)])
		List<List<Part>> words = new ArrayList<>();
		List<Part> curWord = new ArrayList<>();
		boolean highlight = false;
		StringBuilder cur = new StringBuilder();

		for (int i = 0; i < raw.length(); i++) {
			char c = raw.charAt(i);
			if (c == '_') {
				if (!cur.isEmpty()) {
					curWord.add(new Part(cur.toString(), highlight));
					cur.setLength(0);
				}
				highlight = !highlight;
			} else if (c == ' ') {
				if (!cur.isEmpty()) {
					curWord.add(new Part(cur.toString(), highlight));
					cur.setLength(0);
				}
				if (!curWord.isEmpty()) {
					words.add(curWord);
					curWord = new ArrayList<>();
				}
			} else {
				cur.append(c);
			}
		}
		if (!cur.isEmpty()) {
			curWord.add(new Part(cur.toString(), highlight));
		}
		if (!curWord.isEmpty()) {
			words.add(curWord);
		}

		Style bodyStyle = Style.EMPTY.withColor(COLOR_BODY);
		Style hlStyle = Style.EMPTY.withColor(COLOR_HIGHLIGHT);

		List<Component> result = new ArrayList<>();
		MutableComponent line = Component.empty();
		int lineLen = 0;
		for (List<Part> word : words) {
			int wordLen = 0;
			for (Part p : word) wordLen += p.text().length();
			int addLen = (lineLen == 0 ? 0 : 1) + wordLen;
			if (lineLen > 0 && lineLen + addLen > WRAP_LIMIT) {
				result.add(line);
				line = Component.empty();
				lineLen = 0;
			}
			if (lineLen > 0) {
				line.append(Component.literal(" ").withStyle(bodyStyle));
				lineLen++;
			}
			for (Part p : word) {
				line.append(Component.literal(p.text()).withStyle(p.highlighted() ? hlStyle : bodyStyle));
			}
			lineLen += wordLen;
		}
		if (lineLen > 0) {
			result.add(line);
		}
		return result;
	}
}
