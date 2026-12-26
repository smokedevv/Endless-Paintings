package ua.smokedev1.endlesspaintings.client.screen;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.client.EndlessPaintingsClient;
import ua.smokedev1.endlesspaintings.client.texture.ClientImageManager;
import ua.smokedev1.endlesspaintings.network.payload.AdminPaintingActionPayload;
import ua.smokedev1.endlesspaintings.network.payload.OpenAdminGalleryPayload;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Handcrafted warm oak & parchment Admin Gallery GUI (/endlesspaintings or /endlesspaintings gui).
 * Displays all server paintings, authors, live streamed preview, search/filter, and 1-click moderation actions.
 */
public final class AdminGalleryScreen extends Screen {
	private static final int GUI_W = 324;
	private static final int GUI_H = 224;
	private static final ResourceLocation ADMIN_GUI_TEX = EndlessPaintingsMod.id("textures/gui/admin_gallery.png");
	private static final ResourceLocation PAINT_ICONS = EndlessPaintingsMod.id("textures/gui/paint_icons.png");
	private static final int ICON_ATLAS_W = 288;
	private static final int ICON_ATLAS_H = 12;
	private static final int ROWS_PER_PAGE = 8;
	private static final int ROW_H = 19;

	private enum FilterMode {
		ALL("gui.endless_paintings.admin.filter_all"),
		ACTIVE("gui.endless_paintings.admin.filter_active"),
		BANNED("gui.endless_paintings.admin.filter_banned");

		final String langKey;

		FilterMode(String langKey) {
			this.langKey = langKey;
		}
	}

	private List<OpenAdminGalleryPayload.Entry> allEntries = List.of();
	private List<OpenAdminGalleryPayload.Entry> filteredEntries = List.of();
	private long totalUsedBytes;
	private long diskQuotaBytes;

	private FilterMode filterMode = FilterMode.ALL;
	private int page = 0;
	private @Nullable String selectedHash = null;
	private int copiedFeedbackTicks = 0;

	private int leftPos;
	private int topPos;

	private EditBox searchBox;
	private OakButton filterButton;
	private OakButton refreshButton;
	private OakButton prevPageButton;
	private OakButton nextPageButton;
	private OakButton banToggleButton;
	private OakButton deleteButton;
	private OakButton giveCopyButton;
	private OakButton copyHashButton;

	public AdminGalleryScreen(OpenAdminGalleryPayload initial) {
		super(Component.translatable("gui.endless_paintings.admin.title"));
		this.allEntries = initial.entries();
		this.totalUsedBytes = initial.totalUsedBytes();
		this.diskQuotaBytes = initial.diskQuotaBytes();
	}

	public void updateData(OpenAdminGalleryPayload payload) {
		this.allEntries = payload.entries();
		this.totalUsedBytes = payload.totalUsedBytes();
		this.diskQuotaBytes = payload.diskQuotaBytes();
		rebuildFilteredList();
		updateButtons();
	}

	@Override
	protected void init() {
		super.init();
		this.leftPos = (this.width - GUI_W) / 2;
		this.topPos = (this.height - GUI_H) / 2;

		int lx = this.leftPos;
		int ty = this.topPos;

		String prevSearch = this.searchBox != null ? this.searchBox.getValue() : "";
		this.searchBox = new EditBox(this.font, lx + 11, ty + 23, 114, 12, Component.translatable("gui.endless_paintings.admin.search"));
		this.searchBox.setMaxLength(48);
		this.searchBox.setBordered(false);
		this.searchBox.setTextColor(0xF5EFE6);
		this.searchBox.setValue(prevSearch);
		this.searchBox.setResponder(s -> {
			page = 0;
			rebuildFilteredList();
			updateButtons();
		});
		addRenderableWidget(this.searchBox);

		this.filterButton = addRenderableWidget(new OakButton(lx + 130, ty + 20, 56, 16,
				Component.translatable(filterMode.langKey), b -> {
			FilterMode[] all = FilterMode.values();
			filterMode = all[(filterMode.ordinal() + 1) % all.length];
			filterButton.setMessage(Component.translatable(filterMode.langKey));
			page = 0;
			rebuildFilteredList();
			updateButtons();
		}));

		this.refreshButton = addRenderableWidget(new OakButton(lx + GUI_W - 24, ty + 4, 16, 13,
				Component.empty(), b -> ClientPlayNetworking.send(new AdminPaintingActionPayload(AdminPaintingActionPayload.ACTION_REFRESH, "")), false, 20));

		// Pagination under list with crisp arrow icons
		this.prevPageButton = addRenderableWidget(new OakButton(lx + 9, ty + 199, 28, 16,
				Component.empty(), b -> {
			if (page > 0) {
				page--;
				updateButtons();
			}
		}, false, 21));
		this.nextPageButton = addRenderableWidget(new OakButton(lx + 158, ty + 199, 28, 16,
				Component.empty(), b -> {
			if (page + 1 < totalPages()) {
				page++;
				updateButtons();
			}
		}, false, 22));

		// Right panel moderation buttons (2x2 grid: Ban/Unban + Delete, Give + Copy Hash)
		int rx = lx + 194;
		this.banToggleButton = addRenderableWidget(new OakButton(rx, ty + 165, 59, 16,
				Component.translatable("gui.endless_paintings.admin.ban"), b -> toggleBanSelected(), false, 18));
		this.deleteButton = addRenderableWidget(new OakButton(rx + 62, ty + 165, 59, 16,
				Component.translatable("gui.endless_paintings.admin.delete"), b -> deleteSelected(), true, 23));
		this.giveCopyButton = addRenderableWidget(new OakButton(rx, ty + 183, 59, 16,
				Component.translatable("gui.endless_paintings.admin.give"), b -> giveCopySelected(), false, 19));
		this.copyHashButton = addRenderableWidget(new OakButton(rx + 62, ty + 183, 59, 16,
				Component.translatable("gui.endless_paintings.admin.copy_hash"), b -> copyHashSelected(), false, 16));

		rebuildFilteredList();
		updateButtons();
	}

	private void rebuildFilteredList() {
		String query = searchBox != null ? searchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
		List<OpenAdminGalleryPayload.Entry> out = new ArrayList<>();
		for (OpenAdminGalleryPayload.Entry e : allEntries) {
			if (filterMode == FilterMode.ACTIVE && e.banned()) continue;
			if (filterMode == FilterMode.BANNED && !e.banned()) continue;
			if (!query.isEmpty()) {
				boolean matchAuthor = e.authorName().toLowerCase(Locale.ROOT).contains(query);
				boolean matchHash = e.hash().toLowerCase(Locale.ROOT).contains(query);
				if (!matchAuthor && !matchHash) continue;
			}
			out.add(e);
		}
		this.filteredEntries = out;
		if (page >= totalPages()) {
			page = Math.max(0, totalPages() - 1);
		}
		// Keep current selection if still in filtered list; otherwise select first
		if (selectedHash == null || findSelected() == null) {
			selectedHash = filteredEntries.isEmpty() ? null : filteredEntries.get(0).hash();
		}
	}

	private @Nullable OpenAdminGalleryPayload.Entry findSelected() {
		if (selectedHash == null) return null;
		for (OpenAdminGalleryPayload.Entry e : filteredEntries) {
			if (e.hash().equals(selectedHash)) return e;
		}
		return null;
	}

	private int totalPages() {
		return Math.max(1, (filteredEntries.size() + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE);
	}

	private void updateButtons() {
		OpenAdminGalleryPayload.Entry sel = findSelected();
		boolean hasSel = sel != null;
		if (prevPageButton != null) prevPageButton.active = page > 0;
		if (nextPageButton != null) nextPageButton.active = page + 1 < totalPages();
		if (banToggleButton != null) {
			banToggleButton.active = hasSel;
			banToggleButton.setMessage(Component.translatable(
					(hasSel && sel.banned()) ? "gui.endless_paintings.admin.unban" : "gui.endless_paintings.admin.ban"));
		}
		if (deleteButton != null) deleteButton.active = hasSel;
		if (giveCopyButton != null) giveCopyButton.active = hasSel;
		if (copyHashButton != null) {
			copyHashButton.active = hasSel;
			copyHashButton.setMessage(Component.translatable(
					copiedFeedbackTicks > 0 ? "gui.endless_paintings.admin.copied" : "gui.endless_paintings.admin.copy_hash"));
		}
	}

	private void toggleBanSelected() {
		OpenAdminGalleryPayload.Entry sel = findSelected();
		if (sel == null) return;
		if (sel.banned()) {
			ClientPlayNetworking.send(new AdminPaintingActionPayload(AdminPaintingActionPayload.ACTION_UNBAN, sel.hash()));
			return;
		}
		confirmThenSend(AdminPaintingActionPayload.ACTION_BAN, sel.hash(), "gui.endless_paintings.admin.confirm_ban");
	}

	/** Ban and delete can't be undone from here: ask first, then come back to this screen. */
	private void confirmThenSend(byte action, String hash, String questionKey) {
		if (this.minecraft == null) return;
		Screen back = this;
		this.minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(ok -> {
			if (ok) {
				ClientPlayNetworking.send(new AdminPaintingActionPayload(action, hash));
			}
			this.minecraft.setScreen(back);
		}, Component.translatable(questionKey), Component.literal(hash.substring(0, Math.min(16, hash.length())) + "…")));
	}

	private void deleteSelected() {
		OpenAdminGalleryPayload.Entry sel = findSelected();
		if (sel == null) return;
		confirmThenSend(AdminPaintingActionPayload.ACTION_DELETE, sel.hash(), "gui.endless_paintings.admin.confirm_delete");
	}

	private void giveCopySelected() {
		OpenAdminGalleryPayload.Entry sel = findSelected();
		if (sel == null) return;
		ClientPlayNetworking.send(new AdminPaintingActionPayload(AdminPaintingActionPayload.ACTION_GIVE_COPY, sel.hash()));
	}

	private void copyHashSelected() {
		OpenAdminGalleryPayload.Entry sel = findSelected();
		if (sel == null || this.minecraft == null) return;
		this.minecraft.keyboardHandler.setClipboard(sel.hash());
		copiedFeedbackTicks = 40;
		updateButtons();
	}

	@Override
	public void tick() {
		super.tick();
		if (copiedFeedbackTicks > 0) {
			copiedFeedbackTicks--;
			if (copiedFeedbackTicks == 0) {
				updateButtons();
			}
		}
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0) {
			int listX = leftPos + 9;
			int listY = topPos + 40;
			int listW = 177;
			int start = page * ROWS_PER_PAGE;
			for (int i = 0; i < ROWS_PER_PAGE; i++) {
				int idx = start + i;
				if (idx >= filteredEntries.size()) break;
				int ry = listY + i * ROW_H;
				if (mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_H - 1) {
					selectedHash = filteredEntries.get(idx).hash();
					updateButtons();
					return true;
				}
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY > 0 && page > 0) {
			page--;
			updateButtons();
			return true;
		} else if (scrollY < 0 && page + 1 < totalPages()) {
			page++;
			updateButtons();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		renderGalleryTooltips(g, mouseX, mouseY);
	}

	private void renderGalleryTooltips(GuiGraphics g, int mouseX, int mouseY) {
		int lx = this.leftPos;
		int ty = this.topPos;
		int listX = lx + 9;
		int listY = ty + 40;
		int listW = 177;

		int start = page * ROWS_PER_PAGE;
		for (int i = 0; i < ROWS_PER_PAGE; i++) {
			int idx = start + i;
			if (idx >= filteredEntries.size()) break;
			int ry = listY + 1 + i * ROW_H;
			if (mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_H - 1) {
				OpenAdminGalleryPayload.Entry e = filteredEntries.get(idx);
				List<Component> lines = List.of(
						Component.translatable("tooltip.endless_paintings.author", e.authorName()).withStyle(net.minecraft.ChatFormatting.GOLD),
						Component.literal(e.width() + "×" + e.height() + " px • " + formatBytes(e.sizeBytes())).withStyle(net.minecraft.ChatFormatting.GRAY),
						Component.translatable(e.banned() ? "gui.endless_paintings.admin.status_banned" : "gui.endless_paintings.admin.status_active")
								.withStyle(e.banned() ? net.minecraft.ChatFormatting.RED : net.minecraft.ChatFormatting.GREEN),
						Component.literal("#" + e.hash().substring(0, Math.min(16, e.hash().length()))).withStyle(net.minecraft.ChatFormatting.DARK_GRAY)
				);
				AtelierWidgets.renderTooltip(g, this.font, lines, mouseX, mouseY, this.width, this.height);
				return;
			}
		}

		OpenAdminGalleryPayload.Entry sel = findSelected();
		int frameX = lx + 200;
		int frameY = ty + 22;
		int frameSize = 108;
		if (sel != null && mouseX >= frameX && mouseX < frameX + frameSize && mouseY >= frameY && mouseY < frameY + frameSize) {
			List<Component> lines = List.of(
					Component.translatable("tooltip.endless_paintings.author", sel.authorName()).withStyle(net.minecraft.ChatFormatting.GOLD),
					Component.literal(sel.width() + "×" + sel.height() + " px • " + formatBytes(sel.sizeBytes())).withStyle(net.minecraft.ChatFormatting.GRAY),
					Component.literal("#" + sel.hash().substring(0, Math.min(20, sel.hash().length()))).withStyle(net.minecraft.ChatFormatting.DARK_GRAY)
			);
			AtelierWidgets.renderTooltip(g, this.font, lines, mouseX, mouseY, this.width, this.height);
		}
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(g, mouseX, mouseY, partialTick);

		int lx = this.leftPos;
		int ty = this.topPos;

		// 1. Real handcrafted pixel-art PNG texture for Admin Gallery (resource-pack friendly!)
		g.blit(ADMIN_GUI_TEX, lx, ty, 0, 0, GUI_W, GUI_H, GUI_W, GUI_H);

		// Title + storage summary on dark walnut header
		g.drawString(this.font, AtelierWidgets.styled(this.title), lx + 9, ty + 6, 0xFFFFF6E6, true);
		String storageText = allEntries.size() + " • " + formatBytes(totalUsedBytes) + " / " + formatBytes(diskQuotaBytes);
		int sw = this.font.width(storageText);
		g.drawString(this.font, storageText, lx + GUI_W - 28 - sw, ty + 6, 0xFFEED07A, false);

		// Search input placeholder hint
		if (searchBox != null && searchBox.getValue().isEmpty() && !searchBox.isFocused()) {
			g.enableScissor(lx + 11, ty + 21, lx + 125, ty + 35);
			g.drawString(this.font, Component.translatable("gui.endless_paintings.admin.search"), lx + 12, ty + 24, 0xFF9C846B, false);
			g.disableScissor();
		}

		// 2. Left paintings list rows inside textured container
		int listX = lx + 9;
		int listY = ty + 40;
		int listW = 177;
		int listH = ROWS_PER_PAGE * ROW_H + 2;

		if (filteredEntries.isEmpty()) {
			Component empty = Component.translatable("gui.endless_paintings.admin.empty");
			int ew = this.font.width(empty);
			g.drawString(this.font, empty, listX + (listW - ew) / 2, listY + listH / 2 - 4, 0xFF6B4828, false);
		} else {
			int start = page * ROWS_PER_PAGE;
			for (int i = 0; i < ROWS_PER_PAGE; i++) {
				int idx = start + i;
				if (idx >= filteredEntries.size()) break;
				OpenAdminGalleryPayload.Entry entry = filteredEntries.get(idx);
				int ry = listY + 1 + i * ROW_H;
				boolean selected = entry.hash().equals(selectedHash);
				boolean hovered = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_H - 1;

				int rowBg = selected ? 0xFF7D5632 : (hovered ? 0xFFB89E7A : (i % 2 == 0 ? 0xFFD4C1A4 : 0xFFCBB697));
				int rowBorder = selected ? 0xFFEED07A : 0xFF9E8462;
				g.fill(listX + 1, ry, listX + listW - 1, ry + ROW_H - 1, rowBorder);
				g.fill(listX + 2, ry + 1, listX + listW - 2, ry + ROW_H - 2, rowBg);

				// Status dot (green active / red banned)
				int dotColor = entry.banned() ? 0xFFC93B2B : 0xFF4F9A48;
				g.fill(listX + 5, ry + 6, listX + 9, ry + 11, dotColor);

				int textColor = selected ? 0xFFFFFDF7 : 0xFF3B2818;
				int subColor = selected ? 0xFFE8DFCE : 0xFF6B4828;

				g.enableScissor(listX + 12, ry + 1, listX + listW - 36, ry + ROW_H - 1);
				g.drawString(this.font, entry.authorName(), listX + 13, ry + 5, textColor, false);
				g.disableScissor();

				String dims = entry.width() + "×" + entry.height();
				int dw = this.font.width(dims);
				g.drawString(this.font, dims, listX + listW - 4 - dw, ry + 5, subColor, false);
			}
		}

		// Page indicator between ← and →
		String pageStr = (page + 1) + " / " + totalPages();
		int pw = this.font.width(pageStr);
		g.drawString(this.font, pageStr, lx + 9 + (177 - pw) / 2, ty + 203, 0xFF5A402A, false);

		// 3. Right Inspector: Live Preview inside textured gallery frame + Metadata
		int rx = lx + 194;
		int frameX = rx + 6;
		int frameY = ty + 22;
		int frameSize = 108;

		OpenAdminGalleryPayload.Entry sel = findSelected();
		if (sel != null) {
			renderLivePreview(g, sel, frameX + 3, frameY + 3, frameSize - 6);

			g.enableScissor(rx, ty + 131, rx + 121, ty + 163);
			g.drawString(this.font, Component.translatable("tooltip.endless_paintings.author", sel.authorName()),
					rx, ty + 132, 0xFF3B2818, false);
			String metaLine = sel.width() + "×" + sel.height() + " • " + formatBytes(sel.sizeBytes());
			g.drawString(this.font, metaLine, rx, ty + 143, 0xFF6B4828, false);
			Component statusComp = Component.translatable(sel.banned()
					? "gui.endless_paintings.admin.status_banned"
					: "gui.endless_paintings.admin.status_active");
			g.drawString(this.font, statusComp, rx, ty + 154, sel.banned() ? 0xFFA6261E : 0xFF3A7A34, false);
			g.disableScissor();

			// Short hash footer
			String shortHash = sel.hash().substring(0, Math.min(12, sel.hash().length()));
			g.drawString(this.font, "#" + shortHash + "...", rx, ty + 204, 0xFF7A5D40, false);
		}
	}

	private void renderLivePreview(GuiGraphics g, OpenAdminGalleryPayload.Entry entry, int vx, int vy, int vSize) {
		ClientImageManager.ResolvedTexture resolved = EndlessPaintingsClient.getImageManager().resolveForRender(entry.hash());
		int tw = resolved.width() > 0 ? resolved.width() : Math.max(1, entry.width());
		int th = resolved.height() > 0 ? resolved.height() : Math.max(1, entry.height());
		float scale = Math.min(vSize / (float) tw, vSize / (float) th);
		int dw = Math.max(1, Math.round(tw * scale));
		int dh = Math.max(1, Math.round(th * scale));
		int dx = vx + (vSize - dw) / 2;
		int dy = vy + (vSize - dh) / 2;
		g.blit(resolved.location(), dx, dy, dw, dh, 0.0f, 0.0f, tw, th, tw, th);
	}

	private static String formatBytes(long bytes) {
		if (bytes < 1024) return bytes + " B";
		if (bytes < 1024 * 1024) return String.format("%.1f KiB", bytes / 1024.0);
		return String.format("%.1f MiB", bytes / (1024.0 * 1024.0));
	}

	private final class OakButton extends Button {
		private final boolean danger;
		private final int iconIndex;

		OakButton(int x, int y, int width, int height, Component message, OnPress onPress) {
			this(x, y, width, height, message, onPress, false, -1);
		}

		OakButton(int x, int y, int width, int height, Component message, OnPress onPress, boolean danger, int iconIndex) {
			super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
			this.danger = danger;
			this.iconIndex = iconIndex;
		}

		@Override
		protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
			int x = getX();
			int y = getY();
			int w = getWidth();
			int h = getHeight();
			boolean hovered = isHoveredOrFocused();

			AtelierWidgets.Style st;
			if (!this.active) {
				st = AtelierWidgets.Style.DISABLED;
			} else if (danger) {
				st = hovered ? AtelierWidgets.Style.DANGER_HOVER : AtelierWidgets.Style.DANGER;
			} else {
				st = hovered ? AtelierWidgets.Style.PARCHMENT_HOVER : AtelierWidgets.Style.PARCHMENT;
			}

			AtelierWidgets.drawButton(g, x, y, w, h, st);

			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			boolean hasText = !getMessage().getString().isEmpty();
			if (iconIndex >= 0 && !hasText) {
				g.blit(PAINT_ICONS, x + (w - 12) / 2, y + (h - 12) / 2, iconIndex * 12, 0, 12, 12, ICON_ATLAS_W, ICON_ATLAS_H);
			} else if (iconIndex >= 0) {
				int tw = font.width(getMessage());
				int maxTextW = w - 18;
				int drawW = Math.min(tw, maxTextW);
				int totalW = 12 + 2 + drawW;
				int startX = x + Math.max(2, (w - totalW) / 2);
				g.blit(PAINT_ICONS, startX, y + (h - 12) / 2, iconIndex * 12, 0, 12, 12, ICON_ATLAS_W, ICON_ATLAS_H);
				AtelierWidgets.drawFittedText(g, font, getMessage(), startX + 14 + drawW / 2, y + h / 2, maxTextW, st.textColor, st.textShadow);
			} else {
				AtelierWidgets.drawFittedText(g, font, getMessage(), x + w / 2, y + h / 2, w - 6, st.textColor, st.textShadow);
			}
			g.disableScissor();
		}
	}
}
