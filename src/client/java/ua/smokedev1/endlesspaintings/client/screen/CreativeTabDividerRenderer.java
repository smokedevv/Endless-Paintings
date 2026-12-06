package ua.smokedev1.endlesspaintings.client.screen;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.registry.ModItems;

/**
 * Renders Create-style section divider banners ("Studio", "Frames") across 9-slot header rows
 * inside the Endless Paintings Creative Tab (100% Fabric API, zero Mixins!).
 */
public final class CreativeTabDividerRenderer {
	private static final ResourceLocation BANNER_STUDIO = EndlessPaintingsMod.id("textures/gui/tab_banner_studio.png");
	private static final ResourceLocation BANNER_FRAMES = EndlessPaintingsMod.id("textures/gui/tab_banner_frames.png");
	private static final ResourceLocation HIDE_TOOLTIP_PHASE = EndlessPaintingsMod.id("hide_tab_spacer_tooltips");
	private static final int BANNER_W = 162;
	private static final int BANNER_H = 18;

	private CreativeTabDividerRenderer() {
	}

	public static void register() {
		// Strip all tooltip lines (including F3+H & mod-name tooltips) for internal Creative Tab banners/spacers
		ItemTooltipCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, HIDE_TOOLTIP_PHASE);
		ItemTooltipCallback.EVENT.register(HIDE_TOOLTIP_PHASE, (stack, context, type, lines) -> {
			if (isInternalSpacer(stack)) {
				lines.clear();
			}
		});

		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			if (!(screen instanceof CreativeModeInventoryScreen creative)) {
				return;
			}
			ScreenEvents.afterRender(creative).register((scr, g, mouseX, mouseY, tickDelta) ->
					renderDividers(creative, g));
			ScreenMouseEvents.allowMouseClick(creative).register((scr, mouseX, mouseY, button) ->
					!isHoveringDividerOrSpacer(creative, mouseX, mouseY));
		});
	}

	private static void renderDividers(CreativeModeInventoryScreen screen, GuiGraphics g) {
		int leftPos = (screen.width - 195) / 2;
		int topPos = (screen.height - 136) / 2;
		var slots = screen.getMenu().slots;
		if (slots.size() < 45) return;

		var font = Minecraft.getInstance().font;
		for (int row = 0; row < 5; row++) {
			Slot first = slots.get(row * 9);
			ItemStack stack = first.getItem();
			Component title = headerTitleFor(stack);
			if (title == null) continue;

			int bx = leftPos + first.x - 1;
			int by = topPos + first.y - 1;
			ResourceLocation tex = stack.is(ModItems.HEADER_FRAMES) ? BANNER_FRAMES : BANNER_STUDIO;
			com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
			g.pose().pushPose();
			g.pose().translate(0.0F, 0.0F, 260.0F);
			g.blit(tex, bx, by, 0, 0, BANNER_W, BANNER_H, BANNER_W, BANNER_H);
			g.drawString(font, AtelierWidgets.styled(title), bx + 6, by + 5, 0xFFF2D488, true);
			g.pose().popPose();
		}
	}

	private static boolean isHoveringDividerOrSpacer(CreativeModeInventoryScreen screen, double mouseX, double mouseY) {
		int leftPos = (screen.width - 195) / 2;
		int topPos = (screen.height - 136) / 2;
		var slots = screen.getMenu().slots;
		int limit = Math.min(45, slots.size());
		for (int i = 0; i < limit; i++) {
			Slot slot = slots.get(i);
			if (!isInternalSpacer(slot.getItem())) continue;
			int sx = leftPos + slot.x - 1;
			int sy = topPos + slot.y - 1;
			if (mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18) {
				return true;
			}
		}
		return false;
	}

	private static Component headerTitleFor(ItemStack stack) {
		if (stack.is(ModItems.HEADER_STUDIO)) {
			return Component.translatable("tab.endless_paintings.studio");
		}
		if (stack.is(ModItems.HEADER_FRAMES)) {
			return Component.translatable("tab.endless_paintings.frames");
		}
		return null;
	}

	private static boolean isInternalSpacer(ItemStack stack) {
		return stack.is(ModItems.TAB_SPACER) || stack.is(ModItems.HEADER_STUDIO) || stack.is(ModItems.HEADER_FRAMES);
	}
}
