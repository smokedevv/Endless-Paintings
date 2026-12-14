package ua.smokedev1.endlesspaintings.client.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ua.smokedev1.endlesspaintings.client.screen.AtelierTooltipContext;
import ua.smokedev1.endlesspaintings.client.screen.AtelierWidgets;

@Mixin(TooltipRenderUtil.class)
public final class TooltipRenderUtilMixin {
	@Inject(
			method = "renderTooltipBackground(Lnet/minecraft/client/gui/GuiGraphics;IIIII)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private static void endlessPaintings$renderAtelierTooltipBg(GuiGraphics guiGraphics, int x, int y, int width, int height, int z, CallbackInfo ci) {
		if (AtelierTooltipContext.shouldUseAtelierStyle()) {
			AtelierWidgets.renderTooltipBackground(guiGraphics, x, y, width, height, z);
			ci.cancel();
		}
	}
}
