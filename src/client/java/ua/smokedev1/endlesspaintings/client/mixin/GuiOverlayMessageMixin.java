package ua.smokedev1.endlesspaintings.client.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ua.smokedev1.endlesspaintings.client.screen.AtelierWidgets;

@Mixin(Gui.class)
public abstract class GuiOverlayMessageMixin {
	@Shadow
	@Nullable
	private Component overlayMessageString;

	@Shadow
	private int overlayMessageTime;

	@Shadow
	public abstract Font getFont();

	@Inject(
			method = "renderOverlayMessage(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void endlessPaintings$renderAtelierActionbar(GuiGraphics guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
		if (this.overlayMessageString == null || this.overlayMessageTime <= 0) {
			return;
		}
		if (!AtelierWidgets.isModActionbarMessage(this.overlayMessageString)) {
			return;
		}
		float remaining = (float) this.overlayMessageTime - deltaTracker.getGameTimeDeltaPartialTick(false);
		int alpha = Math.min(255, (int) (remaining * 255.0F / 20.0F));
		if (alpha > 8) {
			AtelierWidgets.renderActionbarCallout(guiGraphics, this.getFont(), this.overlayMessageString, alpha);
		}
		ci.cancel();
	}
}
