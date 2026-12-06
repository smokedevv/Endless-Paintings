package ua.smokedev1.endlesspaintings.client.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.menu.CopyTableMenu;
import ua.smokedev1.endlesspaintings.registry.ModItems;

public final class CopyTableScreen extends AbstractContainerScreen<CopyTableMenu> {
	private static final ResourceLocation GUI_TEX = EndlessPaintingsMod.id("textures/gui/copy_table.png");
	private static final ItemStack GHOST_PAINTING = new ItemStack(ModItems.CUSTOM_PAINTING);
	private static final ItemStack GHOST_CANVAS = new ItemStack(ModItems.BLANK_CANVAS);
	private static final ItemStack GHOST_PAINT = new ItemStack(ModItems.PAINT_CAN);

	public CopyTableScreen(CopyTableMenu menu, Inventory playerInventory, Component title) {
		super(menu, playerInventory, title);
		this.imageWidth = 176;
		this.imageHeight = 166;
		this.titleLabelX = 8;
		this.titleLabelY = 6;
		this.inventoryLabelX = 8;
		this.inventoryLabelY = 72;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		this.renderTooltip(g, mouseX, mouseY);
	}

	@Override
	protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
		g.blit(GUI_TEX, this.leftPos, this.topPos, 0, 0, this.imageWidth, this.imageHeight, this.imageWidth, this.imageHeight);
		renderGhostIcon(g, CopyTableMenu.SLOT_ORIGINAL, GHOST_PAINTING);
		renderGhostIcon(g, CopyTableMenu.SLOT_CANVAS, GHOST_CANVAS);
		renderGhostIcon(g, CopyTableMenu.SLOT_PAINT, GHOST_PAINT);
		renderGhostIcon(g, CopyTableMenu.SLOT_RESULT, GHOST_PAINTING);
	}

	private void renderGhostIcon(GuiGraphics g, int slotIndex, ItemStack ghost) {
		Slot slot = this.menu.getSlot(slotIndex);
		if (slot.hasItem()) return;
		int x = this.leftPos + slot.x;
		int y = this.topPos + slot.y;
		g.renderFakeItem(ghost, x, y);
		g.pose().pushPose();
		g.pose().translate(0.0F, 0.0F, 200.0F);
		g.fill(x, y, x + 16, y + 16, 0xA8B5A58E);
		g.pose().popPose();
	}

	@Override
	protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
		g.drawString(this.font, AtelierWidgets.styled(this.title), this.titleLabelX, this.titleLabelY, 0xFFFFF6E6, true);
	}

	@Override
	protected void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
		super.renderTooltip(g, mouseX, mouseY);
		if (this.menu.getCarried().isEmpty() && this.hoveredSlot != null && !this.hoveredSlot.hasItem()) {
			Component hint = switch (this.hoveredSlot.index) {
				case CopyTableMenu.SLOT_ORIGINAL -> Component.translatable("gui.endless_paintings.copy_table.slot_original");
				case CopyTableMenu.SLOT_CANVAS -> Component.translatable("gui.endless_paintings.copy_table.slot_canvas");
				case CopyTableMenu.SLOT_PAINT -> Component.translatable("gui.endless_paintings.copy_table.slot_paint");
				case CopyTableMenu.SLOT_RESULT -> Component.translatable("gui.endless_paintings.copy_table.slot_result");
				default -> null;
			};
			if (hint != null) {
				g.renderTooltip(this.font, hint, mouseX, mouseY);
			}
		}
	}
}
