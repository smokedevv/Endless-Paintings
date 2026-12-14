package ua.smokedev1.endlesspaintings.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;

import java.util.List;

/**
 * Tracks whether the tooltip currently being rendered belongs to Endless Paintings
 * (either an item from {@code endless_paintings} in ANY inventory/JEI/REI/EMI UI,
 * or any tooltip inside one of our own mod screens).
 */
public final class AtelierTooltipContext {
	private static final long RECENT_TOOLTIP_WINDOW_NS = 50_000_000L; // 50 ms
	private static final int MAX_STACK_DEPTH = 16;

	private static int stackDepth = 0;
	private static final boolean[] STACK_IS_MOD = new boolean[MAX_STACK_DEPTH];
	private static boolean componentIsMod = false;
	private static boolean lastBuiltIsMod = false;
	private static long lastBuiltTimeNs = 0L;

	private AtelierTooltipContext() {
	}

	public static boolean isModItem(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return false;
		if (stack.is(ua.smokedev1.endlesspaintings.registry.ModItems.TAB_SPACER)
				|| stack.is(ua.smokedev1.endlesspaintings.registry.ModItems.HEADER_STUDIO)
				|| stack.is(ua.smokedev1.endlesspaintings.registry.ModItems.HEADER_FRAMES)) {
			return false;
		}
		var key = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return key != null && EndlessPaintingsMod.MOD_ID.equals(key.getNamespace());
	}

	public static boolean isModScreen(Screen screen) {
		return screen instanceof EaselScreen
				|| screen instanceof CopyTableScreen
				|| screen instanceof AlbumScreen
				|| screen instanceof AdminGalleryScreen;
	}

	public static void pushStack(ItemStack stack) {
		boolean mod = isModItem(stack);
		if (stackDepth < MAX_STACK_DEPTH) {
			STACK_IS_MOD[stackDepth] = mod;
		}
		stackDepth++;
	}

	public static void popStack() {
		if (stackDepth > 0) {
			stackDepth--;
		}
	}

	/** Safety net called every client tick so exceptions inside third-party tooltips never leak state. */
	public static void resetFrame() {
		stackDepth = 0;
		componentIsMod = false;
		lastBuiltIsMod = false;
	}

	public static void onItemTooltipLinesBuilt(ItemStack stack) {
		lastBuiltIsMod = isModItem(stack);
		lastBuiltTimeNs = System.nanoTime();
	}

	public static void onRenderTooltipInternalStart(List<ClientTooltipComponent> components) {
		componentIsMod = false;
		if (components != null) {
			for (ClientTooltipComponent c : components) {
				if (c instanceof ClientPaintingTooltip || c instanceof ClientPaletteTooltip) {
					componentIsMod = true;
					break;
				}
			}
		}
	}

	public static void onRenderTooltipInternalEnd() {
		componentIsMod = false;
		lastBuiltIsMod = false;
	}

	public static boolean shouldUseAtelierStyle() {
		if (stackDepth > 0) {
			int idx = Math.min(stackDepth - 1, MAX_STACK_DEPTH - 1);
			return STACK_IS_MOD[idx];
		}
		if (componentIsMod) {
			return true;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc != null && isModScreen(mc.screen)) {
			return true;
		}
		return lastBuiltIsMod && (System.nanoTime() - lastBuiltTimeNs) <= RECENT_TOOLTIP_WINDOW_NS;
	}
}
