package ua.smokedev1.endlesspaintings.client.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ua.smokedev1.endlesspaintings.client.screen.AtelierTooltipContext;

import java.util.List;

@Mixin(GuiGraphics.class)
public final class GuiGraphicsTooltipMixin {
	@Inject(
			method = "renderTooltip(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;II)V",
			at = @At("HEAD")
	)
	private void endlessPaintings$onRenderItemTooltipHead(Font font, ItemStack stack, int mouseX, int mouseY, CallbackInfo ci) {
		AtelierTooltipContext.pushStack(stack);
	}

	@Inject(
			method = "renderTooltip(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;II)V",
			at = @At("RETURN")
	)
	private void endlessPaintings$onRenderItemTooltipReturn(Font font, ItemStack stack, int mouseX, int mouseY, CallbackInfo ci) {
		AtelierTooltipContext.popStack();
	}

	@Inject(
			method = "renderTooltipInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;)V",
			at = @At("HEAD")
	)
	private void endlessPaintings$onRenderTooltipInternalHead(Font font, List<ClientTooltipComponent> components,
															  int mouseX, int mouseY, ClientTooltipPositioner positioner,
															  CallbackInfo ci) {
		AtelierTooltipContext.onRenderTooltipInternalStart(components);
	}

	@Inject(
			method = "renderTooltipInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;)V",
			at = @At("RETURN")
	)
	private void endlessPaintings$onRenderTooltipInternalReturn(Font font, List<ClientTooltipComponent> components,
																int mouseX, int mouseY, ClientTooltipPositioner positioner,
																CallbackInfo ci) {
		AtelierTooltipContext.onRenderTooltipInternalEnd();
	}
}
