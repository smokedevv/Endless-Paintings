package ua.smokedev1.endlesspaintings.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.block.EaselBlockEntity;
import ua.smokedev1.endlesspaintings.client.EndlessPaintingsClient;
import ua.smokedev1.endlesspaintings.client.texture.ClientEaselDraftCache;
import ua.smokedev1.endlesspaintings.data.EaselAccessMode;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.data.PaintingSize;
import ua.smokedev1.endlesspaintings.menu.EaselMenu;
import ua.smokedev1.endlesspaintings.network.payload.EaselDraftSyncPayload;
import ua.smokedev1.endlesspaintings.network.payload.FinishPaintingPayload;
import ua.smokedev1.endlesspaintings.network.payload.SaveEaselDraftPayload;
import ua.smokedev1.endlesspaintings.network.payload.UpdateEaselAccessPayload;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;

/**
 * Built-in Paint Studio GUI for the Easel (310x232).
 * Features: Brush, Eraser, Fill Bucket, Eyedropper, Line, Rect, Oval,
 * HSV color picker + 16 artist swatches, Undo/Redo, Zoom/Pan, live WIP draft sync,
 * and owner-only Easel Privacy / Trusted Players management.
 */
public final class EaselScreen extends AbstractContainerScreen<EaselMenu> {
	private static final int GUI_W = 310;
	private static final int GUI_H = 232;
	private static final ResourceLocation STUDIO_GUI_TEX = EndlessPaintingsMod.id("textures/gui/easel_studio.png");
	private static final ResourceLocation BUCKET_WIDGET_TEX = EndlessPaintingsMod.id("textures/gui/easel_paint_bucket.png");
	private static final int BUCKET_W = 42;
	private static final int BUCKET_H = 68;
	private static final int BUCKET_OFFSET_X = -40;
	private static final int BUCKET_OFFSET_Y = 18;
	private static final ResourceLocation PAINT_ICONS = EndlessPaintingsMod.id("textures/gui/paint_icons.png");
	private static final int ICON_ATLAS_W = 288;
	private static final int ICON_ATLAS_H = 12;

	private static final int PIXELS_PER_BLOCK = 32;
	private static final int LINEN_BG = 0xFFE8DFCE;
	private static final int MAX_UNDO_STEPS = 25;

	// Canvas viewport inside oak frame
	private static final int FRAME_X = 86;
	private static final int FRAME_Y = 18;
	private static final int FRAME_SIZE = 124;
	private static final int VIEW_X = FRAME_X + 2;
	private static final int VIEW_Y = FRAME_Y + 2;
	private static final int VIEW_SIZE = FRAME_SIZE - 4; // 120x120

	// HSV picker geometry (relative to leftPos, topPos)
	private static final int SV_X = 216;
	private static final int SV_Y = 18;
	private static final int SV_W = 68;
	private static final int SV_H = 46;
	private static final int HUE_X = 288;
	private static final int HUE_Y = 18;
	private static final int HUE_W = 14;
	private static final int HUE_H = 46;

	// Swatch palette geometry (2 rows x 8 cols)
	private static final int SWATCH_X = 216;
	private static final int SWATCH_Y = 68;
	private static final int SWATCH_SIZE = 10;
	private static final int SWATCH_STEP = 11;

	private static final int[] BRUSH_SIZES = {1, 2, 4, 8};

	private static final int[] ARTIST_PALETTE = {
			0xFF221A15, 0xFF5A4636, 0xFF8C633B, 0xFFC9A66B, 0xFFE8DFCE, 0xFFFBF8F1, 0xFF8A949E, 0xFF3E4A56,
			0xFF9E2B25, 0xFFD95B38, 0xFFE3A72F, 0xFF5A8F43, 0xFF2D6B5E, 0xFF326799, 0xFF6B4C8C, 0xFFC76B8B
	};

	private enum Tool {
		BRUSH("gui.endless_paintings.tool.brush"),
		ERASER("gui.endless_paintings.tool.eraser"),
		FILL("gui.endless_paintings.tool.fill"),
		EYEDROPPER("gui.endless_paintings.tool.eyedropper"),
		LINE("gui.endless_paintings.tool.line"),
		RECT("gui.endless_paintings.tool.rect"),
		CIRCLE("gui.endless_paintings.tool.circle"),
		SPRAY("gui.endless_paintings.tool.spray"),
		SHADE("gui.endless_paintings.tool.shade");

		final String langKey;

		Tool(String langKey) {
			this.langKey = langKey;
		}
	}

	// 3-layer pixel canvas (0=BG opaque linen, 1=Main transparent, 2=Details transparent) + flattened composite
	private static final int LAYER_COUNT = 3;
	private PaintingSize selectedSize = PaintingSize.S2X2;
	private int canvasW = selectedSize.width() * PIXELS_PER_BLOCK;
	private int canvasH = selectedSize.height() * PIXELS_PER_BLOCK;
	private int[][] layers = new int[LAYER_COUNT][];
	private final boolean[] layerVisible = {true, true, true};
	private int activeLayer = 1;
	private int[] pixels = new int[canvasW * canvasH];
	private boolean canvasDirty = false;
	private boolean draftModified = false;
	private int autosaveTicks = 0;

	// Symmetry mode: 0=OFF, 1=X, 2=Y, 3=X+Y
	private int symmetryMode = 0;
	// Custom client palettes (4x16)
	private int[][] customPalettes;
	private int activePaletteIndex = 0;
	private boolean updatingHexFromColor = false;

	// Dynamic textures (always released in onClose)
	private @Nullable DynamicTexture canvasTexture;
	private @Nullable ResourceLocation canvasTextureId;
	private @Nullable DynamicTexture svTexture;
	private @Nullable ResourceLocation svTextureId;
	private @Nullable DynamicTexture hueTexture;
	private @Nullable ResourceLocation hueTextureId;

	// Undo / Redo stacks (deep 3-layer snapshots)
	private static final int MAX_CACHED_SESSIONS = 8;
	private static final java.util.Map<net.minecraft.core.BlockPos, SavedSession> SESSION_CACHE =
			new java.util.LinkedHashMap<>(MAX_CACHED_SESSIONS, 0.75F, true) {
				@Override
				protected boolean removeEldestEntry(java.util.Map.Entry<net.minecraft.core.BlockPos, SavedSession> eldest) {
					return size() > MAX_CACHED_SESSIONS;
				}
			};

	private record SavedSession(
			PaintingSize size,
			int canvasW,
			int canvasH,
			int[][] layers,
			boolean[] layerVisible,
			int activeLayer,
			java.util.List<int[][]> undoStack,
			java.util.List<int[][]> redoStack,
			java.util.List<Integer> undoPaintCosts,
			java.util.List<Integer> redoPaintCosts,
			int symmetryMode,
			int flattenedDigest
	) {
	}

	public static void clearSessionCache() {
		SESSION_CACHE.clear();
	}

	private final Deque<int[][]> undoStack = new ArrayDeque<>();
	private final Deque<int[][]> redoStack = new ArrayDeque<>();
	private final Deque<Integer> undoPaintCosts = new ArrayDeque<>();
	private final Deque<Integer> redoPaintCosts = new ArrayDeque<>();
	private static final net.minecraft.world.item.ItemStack GHOST_PAINT_BUCKET =
			new net.minecraft.world.item.ItemStack(ua.smokedev1.endlesspaintings.registry.ModItems.PAINT_BUCKET);

	private int localPaintDelta = 0;
	private int currentStrokeSpent = 0;
	private int outOfPaintTicks = 0;

	// Remembered player preferences across Easel openings (color, palette, tool, brush size)
	private static float rememberedHue = 0.08f;
	private static float rememberedSat = 0.72f;
	private static float rememberedVal = 0.45f;
	private static int rememberedColor = 0xFF734520;
	private static int rememberedPaletteIndex = 0;
	private static Tool rememberedTool = Tool.BRUSH;
	private static int rememberedBrushSizeIndex = 1;

	// Active tool & color state
	private Tool activeTool = rememberedTool;
	private int brushSizeIndex = rememberedBrushSizeIndex;
	private boolean shapeFilled = false;
	private float hue = rememberedHue;
	private float sat = rememberedSat;
	private float val = rememberedVal;
	private int activeColor = rememberedColor;

	// Zoom & pan
	private float zoom = 1.0f;
	private float panX = 0.0f;
	private float panY = 0.0f;

	// Pointer interaction state
	private boolean paintingStroke = false;
	private boolean panning = false;
	private boolean draggingSv = false;
	private boolean draggingHue = false;
	private int lastPx = -1;
	private int lastPy = -1;
	private int shapeStartX = -1;
	private int shapeStartY = -1;
	private int shapeCurrX = -1;
	private int shapeCurrY = -1;

	// UI widgets
	private EditBox titleBox;
	private EditBox trustedNameBox;
	private EditBox hexBox;
	private Button createButton;
	private Button accessToggleButton;
	private Button accessModeButton;
	private Button addTrustedButton;
	private Button brushSizeButton;
	private Button canvasSizeButton;
	private Button clearButton;
	private Button undoButton;
	private Button redoButton;
	private Button zoomResetButton;
	private Button symmetryButton;
	private Button paletteCycleButton;
	private final Button[] removeTrustedButtons = new Button[EaselBlockEntity.MAX_TRUSTED_PLAYERS];

	private boolean showAccessPanel = false;
	private boolean initializedDraft = false;
	private boolean hadInputCanvas = false;
	private int ignoreOwnDraftEchoes = 0;

	public EaselScreen(EaselMenu menu, Inventory playerInventory, Component title) {
		super(menu, playerInventory, title);
		this.imageWidth = GUI_W;
		this.imageHeight = GUI_H;
		this.titleLabelX = 8;
		this.titleLabelY = 6;
		this.inventoryLabelX = 74;
		this.inventoryLabelY = 140;
		this.customPalettes = ua.smokedev1.endlesspaintings.client.config.ClientPaletteStorage.load();
		this.activePaletteIndex = Math.max(0, Math.min(rememberedPaletteIndex, this.customPalettes.length - 1));
		initLayersBlank(canvasW, canvasH);
		this.activeColor = rememberedColor;
	}

	private void initLayersBlank(int w, int h) {
		this.layers = new int[LAYER_COUNT][];
		this.layers[0] = new int[w * h];
		Arrays.fill(this.layers[0], LINEN_BG);
		for (int l = 1; l < LAYER_COUNT; l++) {
			this.layers[l] = new int[w * h];
		}
		this.pixels = new int[w * h];
		flattenLayers();
	}

	private void flattenLayers() {
		int len = canvasW * canvasH;
		if (pixels.length != len) pixels = new int[len];
		Arrays.fill(pixels, LINEN_BG);
		for (int l = 0; l < LAYER_COUNT; l++) {
			if (!layerVisible[l]) continue;
			int[] src = layers[l];
			for (int i = 0; i < len; i++) {
				int c = src[i];
				if ((c >>> 24) != 0) {
					pixels[i] = 0xFF000000 | (c & 0x00FFFFFF);
				}
			}
		}
	}

	private int[][] cloneLayers() {
		int[][] snap = new int[LAYER_COUNT][];
		for (int l = 0; l < LAYER_COUNT; l++) {
			snap[l] = layers[l].clone();
		}
		return snap;
	}

	@Override
	protected void init() {
		super.init();

		if (!initializedDraft) {
			initializedDraft = true;
			hadInputCanvas = menu.hasInputCanvas();
			if (hadInputCanvas) {
				ClientEaselDraftCache.DraftEntry cached = EndlessPaintingsClient.getDraftCache().get(menu.getEaselPos());
				if (cached != null) {
					loadDraftBytes(cached.size(), cached.pngBytes());
				} else {
					EaselBlockEntity be = getEaselBlockEntity();
					if (be != null) {
						resizeCanvas(be.getDraftSize(), false);
					}
				}
			}
		}

		ensureCanvasTexture();
		ensurePickerTextures();

		int lx = this.leftPos;
		int ty = this.topPos;

		// Left utility icon buttons under slots (Undo, Redo, Reset Zoom)
		this.undoButton = addRenderableWidget(new OakButton(lx + 8, ty + 86, 20, 15, Component.empty(), b -> performUndo(), 14));
		this.redoButton = addRenderableWidget(new OakButton(lx + 8, ty + 103, 20, 15, Component.empty(), b -> performRedo(), 15));
		this.zoomResetButton = addRenderableWidget(new OakButton(lx + 8, ty + 120, 20, 15, Component.empty(), b -> resetView(), 16));

		// Tool rail lower controls (compact 2-col brush+size row + clear row with icon)
		this.brushSizeButton = addRenderableWidget(new OakButton(lx + 32, ty + 104, 24, 14, brushSizeLabel(), b -> cycleBrushSize(), -1));
		this.canvasSizeButton = addRenderableWidget(new OakButton(lx + 57, ty + 104, 24, 14, Component.literal(selectedSize.label()), b -> cycleCanvasSize(), -1));
		this.clearButton = addRenderableWidget(new OakButton(lx + 32, ty + 120, 49, 14, Component.translatable("gui.endless_paintings.clear"), b -> clearCanvas(), 17));

		// Top-right Access toggle button (owner/OP only) with brass padlock icon
		this.accessToggleButton = addRenderableWidget(new OakButton(lx + 244, ty + 3, 60, 13, Component.translatable("gui.endless_paintings.access"), b -> {
			showAccessPanel = !showAccessPanel;
			updateRightPanelVisibility();
		}, 18, true, false));

		// Right panel (Normal): Title box + Create button with checkmark icon
		this.titleBox = new EditBox(this.font, lx + 218, ty + 100, 82, 12, Component.translatable("gui.endless_paintings.title_label"));
		this.titleBox.setMaxLength(PaintingData.MAX_TITLE_LENGTH);
		this.titleBox.setBordered(false);
		this.titleBox.setTextColor(0xFFF6E8);
		addRenderableWidget(this.titleBox);

		this.createButton = addRenderableWidget(new OakButton(lx + 216, ty + 118, 86, 22, Component.translatable("gui.endless_paintings.create"), b -> submitPainting(), 19, false, true));

		// Right panel (Access): Mode cycle, trusted remove buttons, add player box + button
		this.accessModeButton = addRenderableWidget(new OakButton(lx + 216, ty + 22, 86, 16, currentAccessModeLabel(), b -> cycleAccessMode()));

		for (int i = 0; i < EaselBlockEntity.MAX_TRUSTED_PLAYERS; i++) {
			final int idx = i;
			this.removeTrustedButtons[i] = addRenderableWidget(new OakButton(lx + 286, ty + 52 + i * 14, 16, 12, Component.literal("×"), b -> removeTrustedAt(idx)));
		}

		this.trustedNameBox = new EditBox(this.font, lx + 218, ty + 100, 82, 12, Component.translatable("gui.endless_paintings.player_name"));
		this.trustedNameBox.setMaxLength(20);
		this.trustedNameBox.setBordered(false);
		this.trustedNameBox.setTextColor(0xF5EFE6);
		addRenderableWidget(this.trustedNameBox);

		this.addTrustedButton = addRenderableWidget(new OakButton(lx + 216, ty + 118, 86, 18, Component.translatable("gui.endless_paintings.add_player"), b -> addTrustedPlayer()));

		// Bottom-right Studio Pro panel (right of player inventory): Symmetry, HEX #RRGGBB, Custom Palettes
		this.symmetryButton = addRenderableWidget(new OakButton(lx + 242, ty + 172, 62, 14, symmetryLabel(), b -> cycleSymmetry(), -1));

		this.hexBox = new EditBox(this.font, lx + 244, ty + 191, 58, 12, Component.literal("#RRGGBB"));
		this.hexBox.setMaxLength(7);
		this.hexBox.setBordered(false);
		this.hexBox.setTextColor(0xF5EFE6);
		this.hexBox.setValue(formatHex(activeColor));
		this.hexBox.setResponder(this::onHexTyped);
		addRenderableWidget(this.hexBox);

		this.paletteCycleButton = addRenderableWidget(new OakButton(lx + 242, ty + 208, 62, 14, paletteLabel(), b -> cyclePalette(), -1));

		updateRightPanelVisibility();
	}

	private Component symmetryLabel() {
		return switch (symmetryMode) {
			case 1 -> Component.translatable("gui.endless_paintings.sym_x");
			case 2 -> Component.translatable("gui.endless_paintings.sym_y");
			case 3 -> Component.translatable("gui.endless_paintings.sym_xy");
			default -> Component.translatable("gui.endless_paintings.sym_off");
		};
	}

	private void cycleSymmetry() {
		symmetryMode = (symmetryMode + 1) % 4;
		if (symmetryButton != null) symmetryButton.setMessage(symmetryLabel());
	}

	private Component paletteLabel() {
		return Component.translatable("gui.endless_paintings.palette_n", activePaletteIndex + 1);
	}

	private void cyclePalette() {
		activePaletteIndex = (activePaletteIndex + 1) % ua.smokedev1.endlesspaintings.client.config.ClientPaletteStorage.PALETTE_COUNT;
		if (paletteCycleButton != null) paletteCycleButton.setMessage(paletteLabel());
	}

	private static String formatHex(int argb) {
		return String.format("#%06X", argb & 0x00FFFFFF);
	}

	private void syncHexBox() {
		if (hexBox == null) return;
		updatingHexFromColor = true;
		hexBox.setValue(formatHex(activeColor));
		updatingHexFromColor = false;
	}

	private void onHexTyped(String raw) {
		if (updatingHexFromColor || raw == null) return;
		String s = raw.trim();
		if (s.startsWith("#")) s = s.substring(1);
		if (s.length() == 6) {
			try {
				int rgb = Integer.parseInt(s, 16);
				this.activeColor = 0xFF000000 | (rgb & 0x00FFFFFF);
				float[] hsv = rgbToHsv(this.activeColor);
				this.hue = hsv[0];
				this.sat = hsv[1];
				this.val = hsv[2];
				refreshSvTexture();
			} catch (NumberFormatException ignored) {
			}
		}
	}

	public void onDraftSynced(EaselDraftSyncPayload payload) {
		if (!payload.easelPos().equals(menu.getEaselPos())) {
			return;
		}
		if (payload.draftPngBytes() != null && payload.draftPngBytes().length > 0 && menu.hasInputCanvas()) {
			if (ignoreOwnDraftEchoes > 0) {
				ignoreOwnDraftEchoes--;
				return;
			}
			loadDraftBytes(PaintingSize.byIndexSafe(payload.sizeIndex()), payload.draftPngBytes());
		} else {
			ignoreOwnDraftEchoes = 0;
			resetLocalCanvas();
		}
	}

	private void resetLocalCanvas() {
		initLayersBlank(canvasW, canvasH);
		undoStack.clear();
		redoStack.clear();
		undoPaintCosts.clear();
		redoPaintCosts.clear();
		SESSION_CACHE.remove(menu.getEaselPos());
		paintingStroke = false;
		canvasDirty = true;
		draftModified = false;
		autosaveTicks = 0;
	}

	private void loadDraftBytes(PaintingSize size, byte[] pngBytes) {
		try {
			BufferedImage bi = ImageIO.read(new ByteArrayInputStream(pngBytes));
			if (bi == null) return;
			resizeCanvas(size, false);
			int w = Math.min(bi.getWidth(), canvasW);
			int h = Math.min(bi.getHeight(), canvasH);
			int[] incoming = new int[canvasW * canvasH];
			Arrays.fill(incoming, LINEN_BG);
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					incoming[y * canvasW + x] = 0xFF000000 | (bi.getRGB(x, y) & 0x00FFFFFF);
				}
			}

			SavedSession cached = SESSION_CACHE.get(menu.getEaselPos());
			if (cached != null && cached.size() == size && cached.canvasW() == canvasW && cached.canvasH() == canvasH
					&& cached.flattenedDigest() == Arrays.hashCode(incoming)) {
				this.layers = deepCopyLayers(cached.layers());
				System.arraycopy(cached.layerVisible(), 0, this.layerVisible, 0, LAYER_COUNT);
				this.activeLayer = cached.activeLayer();
				this.undoStack.clear();
				for (int[][] snap : cached.undoStack()) this.undoStack.addLast(deepCopyLayers(snap));
				this.redoStack.clear();
				for (int[][] snap : cached.redoStack()) this.redoStack.addLast(deepCopyLayers(snap));
				this.undoPaintCosts.clear();
				this.undoPaintCosts.addAll(cached.undoPaintCosts());
				this.redoPaintCosts.clear();
				this.redoPaintCosts.addAll(cached.redoPaintCosts());
				this.symmetryMode = cached.symmetryMode();
				if (symmetryButton != null) symmetryButton.setMessage(symmetryLabel());
			} else {
				initLayersBlank(canvasW, canvasH);
				System.arraycopy(incoming, 0, layers[0], 0, incoming.length);
				undoStack.clear();
				redoStack.clear();
				undoPaintCosts.clear();
				redoPaintCosts.clear();
			}
			flattenLayers();
			canvasDirty = true;
			draftModified = false;
			if (canvasSizeButton != null) {
				canvasSizeButton.setMessage(Component.literal(selectedSize.label()));
			}
		} catch (Exception e) {
			EndlessPaintingsMod.LOGGER.warn("Failed to load easel draft in Paint Studio: {}", e.getMessage());
		}
	}

	private static int[][] deepCopyLayers(int[][] src) {
		int[][] copy = new int[src.length][];
		for (int i = 0; i < src.length; i++) {
			copy[i] = Arrays.copyOf(src[i], src[i].length);
		}
		return copy;
	}

	private @Nullable EaselBlockEntity getEaselBlockEntity() {
		Minecraft mc = this.minecraft;
		if (mc == null || mc.level == null) return null;
		if (mc.level.getBlockEntity(menu.getEaselPos()) instanceof EaselBlockEntity be) {
			return be.resolveLower();
		}
		return null;
	}

	private boolean canManageAccess() {
		EaselBlockEntity be = getEaselBlockEntity();
		Minecraft mc = this.minecraft;
		return be != null && mc != null && mc.player != null && be.isOwnerOrOp(mc.player);
	}

	private Component currentAccessModeLabel() {
		EaselBlockEntity be = getEaselBlockEntity();
		EaselAccessMode mode = be != null ? be.getAccessMode() : EaselAccessMode.PRIVATE;
		return Component.translatable(mode.translationKey());
	}

	private Component brushSizeLabel() {
		return Component.literal(BRUSH_SIZES[brushSizeIndex] + "px");
	}

	private void updateRightPanelVisibility() {
		boolean canManage = canManageAccess();
		if (!canManage) {
			showAccessPanel = false;
		}
		if (accessToggleButton != null) {
			accessToggleButton.visible = canManage;
		}

		boolean normal = !showAccessPanel;
		if (titleBox != null) titleBox.visible = normal;
		if (createButton != null) createButton.visible = normal;

		if (accessModeButton != null) {
			accessModeButton.visible = showAccessPanel;
			accessModeButton.setMessage(currentAccessModeLabel());
		}
		if (trustedNameBox != null) trustedNameBox.visible = showAccessPanel;
		if (addTrustedButton != null) addTrustedButton.visible = showAccessPanel;

		EaselBlockEntity be = getEaselBlockEntity();
		List<EaselBlockEntity.TrustedPlayer> trusted = be != null ? be.getTrustedPlayers() : List.of();
		for (int i = 0; i < removeTrustedButtons.length; i++) {
			if (removeTrustedButtons[i] != null) {
				removeTrustedButtons[i].visible = showAccessPanel && i < trusted.size();
			}
		}
		if (addTrustedButton != null) {
			addTrustedButton.active = showAccessPanel
					&& trusted.size() < EaselBlockEntity.MAX_TRUSTED_PLAYERS
					&& trustedNameBox != null
					&& !trustedNameBox.getValue().trim().isEmpty();
		}
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		if (outOfPaintTicks > 0) {
			outOfPaintTicks--;
		}
		boolean hasCanvas = menu.hasInputCanvas();
		if (hadInputCanvas && !hasCanvas) {
			resetLocalCanvas();
		}
		hadInputCanvas = hasCanvas;

		if (createButton != null) {
			createButton.active = hasCanvas && menu.isOutputEmpty();
		}
		if (undoButton != null) undoButton.active = hasCanvas && !undoStack.isEmpty();
		if (redoButton != null) redoButton.active = hasCanvas && !redoStack.isEmpty();
		if (clearButton != null) clearButton.active = hasCanvas;
		updateRightPanelVisibility();

		// Fast WIP draft sync (~0.5s after a stroke finishes) so SLOT_INPUT immediately becomes an Unfinished Painting
		if (draftModified && hasCanvas) {
			autosaveTicks++;
			if (autosaveTicks >= 10 && !paintingStroke) {
				autosaveTicks = 0;
				sendDraftUpdate();
			}
		}
	}

	// --- Actions ---

	private void cycleBrushSize() {
		brushSizeIndex = (brushSizeIndex + 1) % BRUSH_SIZES.length;
		if (brushSizeButton != null) {
			brushSizeButton.setMessage(brushSizeLabel());
		}
	}

	private void cycleCanvasSize() {
		PaintingSize[] all = PaintingSize.values();
		PaintingSize next = all[(selectedSize.ordinal() + 1) % all.length];
		resizeCanvas(next, true);
		if (canvasSizeButton != null) {
			canvasSizeButton.setMessage(Component.literal(selectedSize.label()));
		}
		resetView();
		draftModified = true;
	}

	private void resizeCanvas(PaintingSize newSize, boolean preserveArt) {
		int newW = newSize.width() * PIXELS_PER_BLOCK;
		int newH = newSize.height() * PIXELS_PER_BLOCK;
		if (newSize == selectedSize && layers[0].length == newW * newH) {
			return;
		}
		int[][] nextLayers = new int[LAYER_COUNT][];
		for (int l = 0; l < LAYER_COUNT; l++) {
			nextLayers[l] = new int[newW * newH];
			if (l == 0) Arrays.fill(nextLayers[l], LINEN_BG);
			if (preserveArt && layers[l].length == canvasW * canvasH) {
				int copyW = Math.min(canvasW, newW);
				int copyH = Math.min(canvasH, newH);
				int srcOffX = (canvasW - copyW) / 2;
				int srcOffY = (canvasH - copyH) / 2;
				int dstOffX = (newW - copyW) / 2;
				int dstOffY = (newH - copyH) / 2;
				for (int y = 0; y < copyH; y++) {
					System.arraycopy(layers[l], (srcOffY + y) * canvasW + srcOffX, nextLayers[l], (dstOffY + y) * newW + dstOffX, copyW);
				}
			}
		}
		this.selectedSize = newSize;
		this.canvasW = newW;
		this.canvasH = newH;
		this.layers = nextLayers;
		this.pixels = new int[newW * newH];
		flattenLayers();
		this.undoStack.clear();
		this.redoStack.clear();
		releaseCanvasTexture();
		ensureCanvasTexture();
		this.canvasDirty = true;
	}

	private void clearCanvas() {
		if (!menu.hasInputCanvas()) return;
		pushUndoSnapshot();
		Arrays.fill(layers[activeLayer], activeLayer == 0 ? LINEN_BG : 0);
		canvasDirty = true;
		draftModified = true;
	}

	private void resetView() {
		this.zoom = 1.0f;
		this.panX = 0.0f;
		this.panY = 0.0f;
	}

	private boolean isInfinitePaint() {
		return this.minecraft != null && this.minecraft.player != null && this.minecraft.player.hasInfiniteMaterials();
	}

	private int getAvailablePaint() {
		return Math.max(0, menu.getPaintLevel() + localPaintDelta);
	}

	private boolean trySpendPaintPixel() {
		if (isInfinitePaint()) {
			return true;
		}
		if (getAvailablePaint() <= 0) {
			outOfPaintTicks = 45;
			return false;
		}
		localPaintDelta--;
		currentStrokeSpent++;
		return true;
	}

	private void flushPaintDelta() {
		if (localPaintDelta != 0 && !isInfinitePaint()) {
			ClientPlayNetworking.send(new ua.smokedev1.endlesspaintings.network.payload.AdjustEaselPaintPayload(
					menu.getEaselPos(), localPaintDelta));
			localPaintDelta = 0;
		}
	}

	private void finalizeStrokePaintCost() {
		if (!undoPaintCosts.isEmpty()) {
			undoPaintCosts.pop();
			undoPaintCosts.push(currentStrokeSpent);
		}
		currentStrokeSpent = 0;
		flushPaintDelta();
	}

	private void pushUndoSnapshot() {
		if (undoStack.size() >= MAX_UNDO_STEPS) {
			undoStack.removeLast();
			if (!undoPaintCosts.isEmpty()) undoPaintCosts.removeLast();
		}
		undoStack.push(cloneLayers());
		undoPaintCosts.push(0);
		currentStrokeSpent = 0;
		redoStack.clear();
		redoPaintCosts.clear();
	}

	private void performUndo() {
		if (!menu.hasInputCanvas() || undoStack.isEmpty()) return;
		int spent = undoPaintCosts.isEmpty() ? 0 : undoPaintCosts.pop();
		redoStack.push(cloneLayers());
		redoPaintCosts.push(spent);
		layers = undoStack.pop();
		if (spent > 0 && !isInfinitePaint()) {
			localPaintDelta += spent;
			flushPaintDelta();
		}
		canvasDirty = true;
		draftModified = true;
	}

	private void performRedo() {
		if (!menu.hasInputCanvas() || redoStack.isEmpty()) return;
		int cost = redoPaintCosts.isEmpty() ? 0 : redoPaintCosts.peek();
		if (cost > 0 && !isInfinitePaint() && getAvailablePaint() < cost) {
			outOfPaintTicks = 45;
			return;
		}
		if (!redoPaintCosts.isEmpty()) redoPaintCosts.pop();
		undoStack.push(cloneLayers());
		undoPaintCosts.push(cost);
		layers = redoStack.pop();
		if (cost > 0 && !isInfinitePaint()) {
			localPaintDelta -= cost;
			flushPaintDelta();
		}
		canvasDirty = true;
		draftModified = true;
	}

	private void cycleAccessMode() {
		EaselBlockEntity be = getEaselBlockEntity();
		if (be == null) return;
		EaselAccessMode[] modes = EaselAccessMode.values();
		EaselAccessMode next = modes[(be.getAccessMode().ordinal() + 1) % modes.length];
		ClientPlayNetworking.send(new UpdateEaselAccessPayload(
				menu.containerId,
				UpdateEaselAccessPayload.ACTION_SET_MODE,
				(byte) next.ordinal(),
				""
		));
	}

	private void addTrustedPlayer() {
		if (trustedNameBox == null) return;
		String name = trustedNameBox.getValue().trim();
		if (name.isEmpty()) return;
		ClientPlayNetworking.send(new UpdateEaselAccessPayload(
				menu.containerId,
				UpdateEaselAccessPayload.ACTION_ADD_TRUSTED,
				(byte) 0,
				name
		));
		trustedNameBox.setValue("");
	}

	private void removeTrustedAt(int index) {
		EaselBlockEntity be = getEaselBlockEntity();
		if (be == null) return;
		List<EaselBlockEntity.TrustedPlayer> list = be.getTrustedPlayers();
		if (index < 0 || index >= list.size()) return;
		ClientPlayNetworking.send(new UpdateEaselAccessPayload(
				menu.containerId,
				UpdateEaselAccessPayload.ACTION_REMOVE_TRUSTED,
				(byte) 0,
				list.get(index).name()
		));
	}

	private void sendDraftUpdate() {
		byte[] png = encodeCanvasPng();
		if (png != null && png.length <= SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES) {
			ignoreOwnDraftEchoes++;
			ClientPlayNetworking.send(new SaveEaselDraftPayload(menu.containerId, (byte) selectedSize.ordinal(), png));
			draftModified = false;
		}
	}

	private void submitPainting() {
		if (!menu.hasInputCanvas() || !menu.isOutputEmpty()) return;
		byte[] png = encodeCanvasPng();
		if (png == null || png.length > FinishPaintingPayload.MAX_PNG_BYTES) return;
		String title = titleBox != null ? titleBox.getValue().trim() : "";
		ClientPlayNetworking.send(new FinishPaintingPayload(
				menu.containerId,
				(byte) selectedSize.ordinal(),
				title,
				ua.smokedev1.endlesspaintings.data.FrameStyle.FRAMELESS.getSerializedName(),
				png
		));
		draftModified = false;
		SESSION_CACHE.remove(menu.getEaselPos());
	}

	private byte @Nullable [] encodeCanvasPng() {
		try {
			flattenLayers();
			byte[] full = writePng(pixels, canvasW, canvasH, 0xFF);
			if (full.length <= SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES) {
				return full;
			}
			// Fallback quantization for ultra-noisy 128x128 canvases so it always fits under 28 KiB C2S limit
			byte[] q6 = writePng(pixels, canvasW, canvasH, 0xFC);
			if (q6.length <= SaveEaselDraftPayload.MAX_DRAFT_PNG_BYTES) {
				return q6;
			}
			return writePng(pixels, canvasW, canvasH, 0xF0);
		} catch (Exception e) {
			EndlessPaintingsMod.LOGGER.error("Failed to encode canvas PNG", e);
			return null;
		}
	}

	private static byte[] writePng(int[] argbPixels, int w, int h, int channelMask) throws Exception {
		BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < h; y++) {
			int row = y * w;
			for (int x = 0; x < w; x++) {
				int c = argbPixels[row + x];
				int r = ((c >> 16) & 0xFF) & channelMask;
				int g = ((c >> 8) & 0xFF) & channelMask;
				int b = (c & 0xFF) & channelMask;
				bi.setRGB(x, y, (r << 16) | (g << 8) | b);
			}
		}
		ByteArrayOutputStream baos = new ByteArrayOutputStream(4096);
		Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("png");
		if (writers.hasNext()) {
			ImageWriter writer = writers.next();
			try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(baos)) {
				writer.setOutput(out);
				ImageWriteParam param = writer.getDefaultWriteParam();
				if (param.canWriteCompressed()) {
					param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
					param.setCompressionQuality(0.0f); // max lossless deflate compression
				}
				writer.write(null, new IIOImage(bi, null, null), param);
			} finally {
				writer.dispose();
			}
		} else {
			ImageIO.write(bi, "png", baos);
		}
		return baos.toByteArray();
	}

	// --- Drawing Primitives ---

	private void stampBrush(int cx, int cy, int color) {
		int size = BRUSH_SIZES[brushSizeIndex];
		int start = -(size - 1) / 2;
		int end = size / 2;
		int rSq = size * size;
		for (int dy = start; dy <= end; dy++) {
			for (int dx = start; dx <= end; dx++) {
				if (size >= 4 && (dx * 2) * (dx * 2) + (dy * 2) * (dy * 2) > rSq + 2) {
					continue;
				}
				setPixel(cx + dx, cy + dy, color);
			}
		}
	}

	private void drawLinePixels(int x0, int y0, int x1, int y1, int color) {
		int dx = Math.abs(x1 - x0);
		int dy = Math.abs(y1 - y0);
		int sx = x0 < x1 ? 1 : -1;
		int sy = y0 < y1 ? 1 : -1;
		int err = dx - dy;
		int cx = x0;
		int cy = y0;
		while (true) {
			stampBrush(cx, cy, color);
			if (cx == x1 && cy == y1) break;
			int e2 = 2 * err;
			if (e2 > -dy) {
				err -= dy;
				cx += sx;
			}
			if (e2 < dx) {
				err += dx;
				cy += sy;
			}
		}
	}

	private void drawRectPixels(int x0, int y0, int x1, int y1, int color, boolean filled) {
		int minX = Math.max(0, Math.min(x0, x1));
		int maxX = Math.min(canvasW - 1, Math.max(x0, x1));
		int minY = Math.max(0, Math.min(y0, y1));
		int maxY = Math.min(canvasH - 1, Math.max(y0, y1));
		if (filled) {
			for (int y = minY; y <= maxY; y++) {
				for (int x = minX; x <= maxX; x++) {
					setPixel(x, y, color);
				}
			}
		} else {
			for (int x = minX; x <= maxX; x++) {
				stampBrush(x, minY, color);
				stampBrush(x, maxY, color);
			}
			for (int y = minY; y <= maxY; y++) {
				stampBrush(minX, y, color);
				stampBrush(maxX, y, color);
			}
		}
	}

	private void drawOvalPixels(int x0, int y0, int x1, int y1, int color, boolean filled) {
		int minX = Math.min(x0, x1);
		int maxX = Math.max(x0, x1);
		int minY = Math.min(y0, y1);
		int maxY = Math.max(y0, y1);
		double cx = (minX + maxX) * 0.5;
		double cy = (minY + maxY) * 0.5;

		if (filled) {
			double rx = (maxX - minX) * 0.5 + 0.35;
			double ry = (maxY - minY) * 0.5 + 0.35;
			int yStart = Math.max(0, minY);
			int yEnd = Math.min(canvasH - 1, maxY);
			int xStart = Math.max(0, minX);
			int xEnd = Math.min(canvasW - 1, maxX);
			for (int y = yStart; y <= yEnd; y++) {
				double ny = (y - cy) / ry;
				for (int x = xStart; x <= xEnd; x++) {
					double nx = (x - cx) / rx;
					if (nx * nx + ny * ny <= 1.0) {
						setPixel(x, y, color);
					}
				}
			}
		} else {
			double rx = Math.max(0.5, (maxX - minX) * 0.5);
			double ry = Math.max(0.5, (maxY - minY) * 0.5);
			int steps = Math.max(32, (int) (Math.PI * 2.0 * Math.max(rx, ry) * 3.0));
			for (int i = 0; i < steps; i++) {
				double a = (i / (double) steps) * Math.PI * 2.0;
				int px = (int) Math.round(cx + Math.cos(a) * rx);
				int py = (int) Math.round(cy + Math.sin(a) * ry);
				stampBrush(px, py, color);
			}
		}
	}

	private void floodFill(int startX, int startY, int fillColor) {
		floodFillSingle(startX, startY, fillColor);
		if (symmetryMode == 1 || symmetryMode == 3) {
			floodFillSingle(canvasW - 1 - startX, startY, fillColor);
		}
		if (symmetryMode == 2 || symmetryMode == 3) {
			floodFillSingle(startX, canvasH - 1 - startY, fillColor);
		}
		if (symmetryMode == 3) {
			floodFillSingle(canvasW - 1 - startX, canvasH - 1 - startY, fillColor);
		}
	}

	private void floodFillSingle(int startX, int startY, int fillColor) {
		if (startX < 0 || startX >= canvasW || startY < 0 || startY >= canvasH) return;
		flattenLayers();
		int[] layer = layers[activeLayer];
		int startIdx = startY * canvasW + startX;
		int targetComposite = pixels[startIdx];
		if (layer[startIdx] == fillColor && targetComposite == fillColor) return;

		boolean[] visited = new boolean[canvasW * canvasH];
		int[] queue = new int[canvasW * canvasH];
		int head = 0;
		int tail = 0;
		queue[tail++] = startIdx;
		visited[startIdx] = true;
		if (layer[startIdx] != fillColor && !trySpendPaintPixel()) return;
		layer[startIdx] = fillColor;

		while (head < tail) {
			int idx = queue[head++];
			int x = idx % canvasW;
			int y = idx / canvasW;
			if (x > 0 && !visited[idx - 1] && pixels[idx - 1] == targetComposite) {
				if (layer[idx - 1] != fillColor && !trySpendPaintPixel()) break;
				visited[idx - 1] = true;
				layer[idx - 1] = fillColor;
				queue[tail++] = idx - 1;
			}
			if (x + 1 < canvasW && !visited[idx + 1] && pixels[idx + 1] == targetComposite) {
				if (layer[idx + 1] != fillColor && !trySpendPaintPixel()) break;
				visited[idx + 1] = true;
				layer[idx + 1] = fillColor;
				queue[tail++] = idx + 1;
			}
			if (y > 0 && !visited[idx - canvasW] && pixels[idx - canvasW] == targetComposite) {
				if (layer[idx - canvasW] != fillColor && !trySpendPaintPixel()) break;
				visited[idx - canvasW] = true;
				layer[idx - canvasW] = fillColor;
				queue[tail++] = idx - canvasW;
			}
			if (y + 1 < canvasH && !visited[idx + canvasW] && pixels[idx + canvasW] == targetComposite) {
				if (layer[idx + canvasW] != fillColor && !trySpendPaintPixel()) break;
				visited[idx + canvasW] = true;
				layer[idx + canvasW] = fillColor;
				queue[tail++] = idx + canvasW;
			}
		}
		canvasDirty = true;
		draftModified = true;
	}

	private void setRawPixel(int x, int y, int color) {
		if (x < 0 || x >= canvasW || y < 0 || y >= canvasH) return;
		int idx = y * canvasW + x;
		if (layers[activeLayer][idx] == color) return;
		if (activeTool != Tool.ERASER && !trySpendPaintPixel()) return;
		layers[activeLayer][idx] = color;
		canvasDirty = true;
		draftModified = true;
	}

	private void setPixel(int x, int y, int color) {
		setRawPixel(x, y, color);
		if (symmetryMode == 1 || symmetryMode == 3) {
			setRawPixel(canvasW - 1 - x, y, color);
		}
		if (symmetryMode == 2 || symmetryMode == 3) {
			setRawPixel(x, canvasH - 1 - y, color);
		}
		if (symmetryMode == 3) {
			setRawPixel(canvasW - 1 - x, canvasH - 1 - y, color);
		}
	}

	private int eraserColor() {
		return activeLayer == 0 ? LINEN_BG : 0;
	}

	private void sprayAt(int cx, int cy, int color) {
		int radius = Math.max(3, BRUSH_SIZES[brushSizeIndex] * 2 + 1);
		int count = Math.max(4, radius * 2);
		java.util.concurrent.ThreadLocalRandom rng = java.util.concurrent.ThreadLocalRandom.current();
		for (int i = 0; i < count; i++) {
			int dx = rng.nextInt(-radius, radius + 1);
			int dy = rng.nextInt(-radius, radius + 1);
			if (dx * dx + dy * dy <= radius * radius) {
				setPixel(cx + dx, cy + dy, color);
			}
		}
	}

	private void shadeAt(int cx, int cy, boolean darken) {
		int size = BRUSH_SIZES[brushSizeIndex];
		int start = -(size - 1) / 2;
		int end = size / 2;
		int delta = darken ? -14 : 14;
		int[] layer = layers[activeLayer];
		for (int dy = start; dy <= end; dy++) {
			for (int dx = start; dx <= end; dx++) {
				int x = cx + dx;
				int y = cy + dy;
				if (x < 0 || x >= canvasW || y < 0 || y >= canvasH) continue;
				int c = layer[y * canvasW + x];
				if ((c >>> 24) == 0) continue;
				int r = Mth.clamp(((c >> 16) & 0xFF) + delta, 0, 255);
				int g = Mth.clamp(((c >> 8) & 0xFF) + delta, 0, 255);
				int b = Mth.clamp((c & 0xFF) + delta, 0, 255);
				setPixel(x, y, 0xFF000000 | (r << 16) | (g << 8) | b);
			}
		}
	}

	private void flipHorizontal() {
		if (!menu.hasInputCanvas()) return;
		pushUndoSnapshot();
		for (int l = 0; l < LAYER_COUNT; l++) {
			int[] layer = layers[l];
			for (int y = 0; y < canvasH; y++) {
				int row = y * canvasW;
				for (int x = 0; x < canvasW / 2; x++) {
					int opp = canvasW - 1 - x;
					int tmp = layer[row + x];
					layer[row + x] = layer[row + opp];
					layer[row + opp] = tmp;
				}
			}
		}
		canvasDirty = true;
		draftModified = true;
	}

	private void flipVertical() {
		if (!menu.hasInputCanvas()) return;
		pushUndoSnapshot();
		for (int l = 0; l < LAYER_COUNT; l++) {
			int[] layer = layers[l];
			for (int y = 0; y < canvasH / 2; y++) {
				int oppY = canvasH - 1 - y;
				int r1 = y * canvasW;
				int r2 = oppY * canvasW;
				for (int x = 0; x < canvasW; x++) {
					int tmp = layer[r1 + x];
					layer[r1 + x] = layer[r2 + x];
					layer[r2 + x] = tmp;
				}
			}
		}
		canvasDirty = true;
		draftModified = true;
	}

	private void rotate90Cw() {
		if (!menu.hasInputCanvas()) return;
		pushUndoSnapshot();
		if (canvasW == canvasH) {
			for (int l = 0; l < LAYER_COUNT; l++) {
				int[] out = new int[canvasW * canvasH];
				for (int y = 0; y < canvasH; y++) {
					for (int x = 0; x < canvasW; x++) {
						out[x * canvasW + (canvasH - 1 - y)] = layers[l][y * canvasW + x];
					}
				}
				layers[l] = out;
			}
		} else {
			var swapped = PaintingSize.fromDimensions(selectedSize.height(), selectedSize.width());
			if (swapped.isPresent()) {
				int oldW = canvasW;
				int oldH = canvasH;
				PaintingSize next = swapped.get();
				int newW = next.width() * PIXELS_PER_BLOCK;
				int newH = next.height() * PIXELS_PER_BLOCK;
				for (int l = 0; l < LAYER_COUNT; l++) {
					int[] out = new int[newW * newH];
					for (int y = 0; y < oldH; y++) {
						for (int x = 0; x < oldW; x++) {
							out[x * newW + (oldH - 1 - y)] = layers[l][y * oldW + x];
						}
					}
					layers[l] = out;
				}
				this.selectedSize = next;
				this.canvasW = newW;
				this.canvasH = newH;
				this.pixels = new int[newW * newH];
				releaseCanvasTexture();
				ensureCanvasTexture();
				if (canvasSizeButton != null) {
					canvasSizeButton.setMessage(Component.literal(selectedSize.label()));
				}
			} else {
				for (int l = 0; l < LAYER_COUNT; l++) {
					int[] layer = layers[l];
					for (int i = 0; i < layer.length / 2; i++) {
						int j = layer.length - 1 - i;
						int tmp = layer[i];
						layer[i] = layer[j];
						layer[j] = tmp;
					}
				}
			}
		}
		canvasDirty = true;
		draftModified = true;
	}

	private void smoothCanvas() {
		if (!menu.hasInputCanvas()) return;
		pushUndoSnapshot();
		int[] layer = layers[activeLayer];
		int[] out = layer.clone();
		for (int y = 1; y < canvasH - 1; y++) {
			for (int x = 1; x < canvasW - 1; x++) {
				int center = layer[y * canvasW + x];
				if ((center >>> 24) == 0) continue;
				int r = 0, g = 0, b = 0, totalW = 0;
				for (int dy = -1; dy <= 1; dy++) {
					for (int dx = -1; dx <= 1; dx++) {
						int c = layer[(y + dy) * canvasW + (x + dx)];
						if ((c >>> 24) == 0) continue;
						int w = (dx == 0 && dy == 0) ? 4 : 1;
						r += ((c >> 16) & 0xFF) * w;
						g += ((c >> 8) & 0xFF) * w;
						b += (c & 0xFF) * w;
						totalW += w;
					}
				}
				if (totalW > 0) {
					out[y * canvasW + x] = 0xFF000000 | ((r / totalW) << 16) | ((g / totalW) << 8) | (b / totalW);
				}
			}
		}
		layers[activeLayer] = out;
		canvasDirty = true;
		draftModified = true;
	}

	// --- Dynamic Textures ---

	private void ensureCanvasTexture() {
		if (canvasTexture != null) return;
		NativeImage img = new NativeImage(canvasW, canvasH, false);
		canvasTexture = new DynamicTexture(img);
		canvasTextureId = EndlessPaintingsMod.id("dynamic/easel_studio_canvas");
		Minecraft.getInstance().getTextureManager().register(canvasTextureId, canvasTexture);
		canvasDirty = true;
	}

	private void uploadCanvasIfDirty() {
		if (!canvasDirty || canvasTexture == null) return;
		flattenLayers();
		NativeImage img = canvasTexture.getPixels();
		if (img == null) return;
		for (int y = 0; y < canvasH; y++) {
			int row = y * canvasW;
			for (int x = 0; x < canvasW; x++) {
				img.setPixelRGBA(x, y, argbToAbgr(pixels[row + x]));
			}
		}
		canvasTexture.upload();
		canvasDirty = false;
	}

	private void ensurePickerTextures() {
		Minecraft mc = Minecraft.getInstance();
		if (hueTexture == null) {
			NativeImage hueImg = new NativeImage(HUE_W, HUE_H, false);
			for (int y = 0; y < HUE_H; y++) {
				float h = y / (float) (HUE_H - 1);
				int abgr = argbToAbgr(hsvToRgb(h, 1.0f, 1.0f));
				for (int x = 0; x < HUE_W; x++) {
					hueImg.setPixelRGBA(x, y, abgr);
				}
			}
			hueTexture = new DynamicTexture(hueImg);
			hueTextureId = EndlessPaintingsMod.id("dynamic/easel_hue_bar");
			mc.getTextureManager().register(hueTextureId, hueTexture);
		}
		if (svTexture == null) {
			NativeImage svImg = new NativeImage(SV_W, SV_H, false);
			svTexture = new DynamicTexture(svImg);
			svTextureId = EndlessPaintingsMod.id("dynamic/easel_sv_box");
			mc.getTextureManager().register(svTextureId, svTexture);
			refreshSvTexture();
		}
	}

	private void refreshSvTexture() {
		if (svTexture == null) return;
		NativeImage img = svTexture.getPixels();
		if (img == null) return;
		for (int y = 0; y < SV_H; y++) {
			float v = 1.0f - (y / (float) (SV_H - 1));
			for (int x = 0; x < SV_W; x++) {
				float s = x / (float) (SV_W - 1);
				img.setPixelRGBA(x, y, argbToAbgr(hsvToRgb(hue, s, v)));
			}
		}
		svTexture.upload();
	}

	private void releaseCanvasTexture() {
		Minecraft mc = Minecraft.getInstance();
		if (canvasTexture != null) {
			if (canvasTextureId != null && mc != null) {
				mc.getTextureManager().release(canvasTextureId);
			}
			canvasTexture.close();
			canvasTexture = null;
			canvasTextureId = null;
		}
	}

	private void releaseAllTextures() {
		releaseCanvasTexture();
		Minecraft mc = Minecraft.getInstance();
		if (svTexture != null) {
			if (svTextureId != null && mc != null) mc.getTextureManager().release(svTextureId);
			svTexture.close();
			svTexture = null;
			svTextureId = null;
		}
		if (hueTexture != null) {
			if (hueTextureId != null && mc != null) mc.getTextureManager().release(hueTextureId);
			hueTexture.close();
			hueTexture = null;
			hueTextureId = null;
		}
	}

	@Override
	protected void slotClicked(net.minecraft.world.inventory.Slot slot, int slotId, int mouseButton, net.minecraft.world.inventory.ClickType type) {
		if (slot != null && slot.index == EaselMenu.SLOT_INPUT && draftModified && menu.hasInputCanvas()) {
			sendDraftUpdate();
		}
		super.slotClicked(slot, slotId, mouseButton, type);
	}

	@Override
	protected boolean hasClickedOutside(double mouseX, double mouseY, int guiLeft, int guiTop, int mouseButton) {
		// Treat the side-attached Paint Bucket widget as inside the GUI so clicking SLOT_PAINT never drops items
		if (mouseX >= guiLeft + BUCKET_OFFSET_X && mouseX < guiLeft + BUCKET_OFFSET_X + BUCKET_W
				&& mouseY >= guiTop + BUCKET_OFFSET_Y && mouseY < guiTop + BUCKET_OFFSET_Y + BUCKET_H) {
			return false;
		}
		return super.hasClickedOutside(mouseX, mouseY, guiLeft, guiTop, mouseButton);
	}

	@Override
	public void onClose() {
		rememberedHue = this.hue;
		rememberedSat = this.sat;
		rememberedVal = this.val;
		rememberedColor = this.activeColor;
		rememberedPaletteIndex = this.activePaletteIndex;
		rememberedTool = this.activeTool;
		rememberedBrushSizeIndex = this.brushSizeIndex;
		flushPaintDelta();
		if (menu.hasInputCanvas()) {
			if (draftModified) {
				sendDraftUpdate();
			}
			flattenLayers();
			java.util.List<int[][]> savedUndo = new java.util.ArrayList<>(undoStack.size());
			for (int[][] snap : undoStack) savedUndo.add(deepCopyLayers(snap));
			java.util.List<int[][]> savedRedo = new java.util.ArrayList<>(redoStack.size());
			for (int[][] snap : redoStack) savedRedo.add(deepCopyLayers(snap));
			SESSION_CACHE.put(menu.getEaselPos(), new SavedSession(
					selectedSize, canvasW, canvasH,
					deepCopyLayers(layers), Arrays.copyOf(layerVisible, LAYER_COUNT), activeLayer,
					savedUndo, savedRedo,
					new java.util.ArrayList<>(undoPaintCosts), new java.util.ArrayList<>(redoPaintCosts),
					symmetryMode, Arrays.hashCode(pixels)
			));
		} else {
			SESSION_CACHE.remove(menu.getEaselPos());
		}
		releaseAllTextures();
		super.onClose();
	}

	// --- Coordinate Mapping (Canvas <-> Screen) ---

	private float[] getCanvasDrawRect() {
		float scale = Math.min(VIEW_SIZE / (float) canvasW, VIEW_SIZE / (float) canvasH) * zoom;
		float drawW = canvasW * scale;
		float drawH = canvasH * scale;
		float maxPanX = Math.max(0.0f, (drawW - VIEW_SIZE) * 0.5f + 16.0f);
		float maxPanY = Math.max(0.0f, (drawH - VIEW_SIZE) * 0.5f + 16.0f);
		panX = Mth.clamp(panX, -maxPanX, maxPanX);
		panY = Mth.clamp(panY, -maxPanY, maxPanY);
		float x = leftPos + VIEW_X + (VIEW_SIZE - drawW) * 0.5f + panX;
		float y = topPos + VIEW_Y + (VIEW_SIZE - drawH) * 0.5f + panY;
		return new float[]{x, y, drawW, drawH, scale};
	}

	private boolean isInsideViewport(double mx, double my) {
		int vx = leftPos + VIEW_X;
		int vy = topPos + VIEW_Y;
		return mx >= vx && mx < vx + VIEW_SIZE && my >= vy && my < vy + VIEW_SIZE;
	}

	private int @Nullable [] screenToCanvasPixel(double mx, double my) {
		float[] r = getCanvasDrawRect();
		int px = (int) Math.floor((mx - r[0]) / r[4]);
		int py = (int) Math.floor((my - r[1]) / r[4]);
		if (px < 0 || px >= canvasW || py < 0 || py >= canvasH) {
			return null;
		}
		return new int[]{px, py};
	}

	// --- Input Handling ---

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		// Tool buttons in left rail (2 cols x 4 rows)
		if (button == 0 && handleToolButtonClick(mouseX, mouseY)) {
			return true;
		}

		// Layer pills click (left = select active layer, right = toggle visibility)
		if ((button == 0 || button == 1) && handleLayerPillClick(mouseX, mouseY, button)) {
			return true;
		}

		// Right panel color picker & swatches (when not in access panel)
		if (!showAccessPanel && (button == 0 || button == 1)) {
			if (button == 0 && handleSvClick(mouseX, mouseY)) {
				draggingSv = true;
				return true;
			}
			if (button == 0 && handleHueClick(mouseX, mouseY)) {
				draggingHue = true;
				return true;
			}
			if (handleSwatchClick(mouseX, mouseY, button)) {
				return true;
			}
		}

		// Canvas interaction
		if (isInsideViewport(mouseX, mouseY)) {
			if (button == 1 || button == 2) {
				panning = true;
				return true;
			}
			if (button == 0) {
				if (!menu.hasInputCanvas()) {
					return true;
				}
				int[] p = screenToCanvasPixel(mouseX, mouseY);
				if (p != null) {
					boolean altDown = hasAltDown();
					if (altDown || activeTool == Tool.EYEDROPPER) {
						pickColorFromCanvas(p[0], p[1]);
						return true;
					}
					if (activeTool == Tool.FILL) {
						pushUndoSnapshot();
						floodFill(p[0], p[1], activeColor);
						finalizeStrokePaintCost();
						return true;
					}
					pushUndoSnapshot();
					paintingStroke = true;
					lastPx = p[0];
					lastPy = p[1];
					shapeStartX = p[0];
					shapeStartY = p[1];
					shapeCurrX = p[0];
					shapeCurrY = p[1];
					if (activeTool == Tool.BRUSH) {
						stampBrush(p[0], p[1], activeColor);
					} else if (activeTool == Tool.ERASER) {
						stampBrush(p[0], p[1], eraserColor());
					} else if (activeTool == Tool.SPRAY) {
						sprayAt(p[0], p[1], activeColor);
					} else if (activeTool == Tool.SHADE) {
						shadeAt(p[0], p[1], hasShiftDown());
					}
					return true;
				}
			}
		}

		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (draggingSv) {
			handleSvClick(mouseX, mouseY);
			return true;
		}
		if (draggingHue) {
			handleHueClick(mouseX, mouseY);
			return true;
		}
		if (panning) {
			panX += (float) dragX;
			panY += (float) dragY;
			return true;
		}
		if (paintingStroke) {
			float[] r = getCanvasDrawRect();
			int px = Mth.clamp((int) Math.floor((mouseX - r[0]) / r[4]), 0, canvasW - 1);
			int py = Mth.clamp((int) Math.floor((mouseY - r[1]) / r[4]), 0, canvasH - 1);
			if (activeTool == Tool.BRUSH) {
				drawLinePixels(lastPx, lastPy, px, py, activeColor);
			} else if (activeTool == Tool.ERASER) {
				drawLinePixels(lastPx, lastPy, px, py, eraserColor());
			} else if (activeTool == Tool.SPRAY) {
				sprayAt(px, py, activeColor);
			} else if (activeTool == Tool.SHADE) {
				shadeAt(px, py, hasShiftDown());
			} else if (activeTool == Tool.LINE || activeTool == Tool.RECT || activeTool == Tool.CIRCLE) {
				shapeCurrX = px;
				shapeCurrY = py;
			}
			lastPx = px;
			lastPy = py;
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		draggingSv = false;
		draggingHue = false;
		panning = false;
		if (paintingStroke) {
			paintingStroke = false;
			if (activeTool == Tool.LINE) {
				drawLinePixels(shapeStartX, shapeStartY, shapeCurrX, shapeCurrY, activeColor);
			} else if (activeTool == Tool.RECT) {
				drawRectPixels(shapeStartX, shapeStartY, shapeCurrX, shapeCurrY, activeColor, shapeFilled);
			} else if (activeTool == Tool.CIRCLE) {
				drawOvalPixels(shapeStartX, shapeStartY, shapeCurrX, shapeCurrY, activeColor, shapeFilled);
			}
			finalizeStrokePaintCost();
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (isInsideViewport(mouseX, mouseY)) {
			float factor = scrollY > 0 ? 1.25f : 0.8f;
			zoom = Mth.clamp(zoom * factor, 1.0f, 6.0f);
			if (zoom <= 1.02f) {
				zoom = 1.0f;
				panX = 0.0f;
				panY = 0.0f;
			}
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if ((titleBox != null && titleBox.isFocused())
				|| (trustedNameBox != null && trustedNameBox.isFocused())
				|| (hexBox != null && hexBox.isFocused())) {
			if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
				if (titleBox != null) titleBox.setFocused(false);
				if (trustedNameBox != null) trustedNameBox.setFocused(false);
				if (hexBox != null) hexBox.setFocused(false);
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_ENTER && trustedNameBox != null && trustedNameBox.isFocused()) {
				addTrustedPlayer();
				return true;
			}
			if (titleBox != null && titleBox.isFocused() && titleBox.keyPressed(keyCode, scanCode, modifiers)) {
				return true;
			}
			if (trustedNameBox != null && trustedNameBox.isFocused() && trustedNameBox.keyPressed(keyCode, scanCode, modifiers)) {
				return true;
			}
			if (hexBox != null && hexBox.isFocused() && hexBox.keyPressed(keyCode, scanCode, modifiers)) {
				return true;
			}
			// Prevent inventory key ('E') from closing screen while typing
			if (this.minecraft != null && this.minecraft.options.keyInventory.matches(keyCode, scanCode)) {
				return true;
			}
			return super.keyPressed(keyCode, scanCode, modifiers);
		}

		if (hasControlDown()) {
			if (keyCode == GLFW.GLFW_KEY_Z) {
				if (hasShiftDown()) performRedo();
				else performUndo();
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_Y) {
				performRedo();
				return true;
			}
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	private boolean handleToolButtonClick(double mx, double my) {
		Tool[] tools = Tool.values();
		// 5 rows x 2 cols = 10 tool rail buttons (9 tools + shape fill toggle)
		for (int i = 0; i < 10; i++) {
			int col = i % 2;
			int row = i / 2;
			int bx = leftPos + 32 + col * 25;
			int by = topPos + 18 + row * 17;
			if (mx >= bx && mx < bx + 24 && my >= by && my < by + 15) {
				if (i < tools.length) {
					activeTool = tools[i];
				} else {
					shapeFilled = !shapeFilled;
				}
				return true;
			}
		}
		// 2x2 Canvas transform buttons in bottom-left (Flip H, Flip V, Rotate 90, Smooth)
		for (int i = 0; i < 4; i++) {
			int col = i % 2;
			int row = i / 2;
			int bx = leftPos + 12 + col * 26;
			int by = topPos + 184 + row * 18;
			if (mx >= bx && mx < bx + 24 && my >= by && my < by + 16) {
				switch (i) {
					case 0 -> flipHorizontal();
					case 1 -> flipVertical();
					case 2 -> rotate90Cw();
					case 3 -> smoothCanvas();
				}
				return true;
			}
		}
		return false;
	}

	private boolean handleLayerPillClick(double mx, double my, int button) {
		for (int l = 0; l < LAYER_COUNT; l++) {
			int bx = leftPos + 242 + l * 21;
			int by = topPos + 152;
			if (mx >= bx && mx < bx + 20 && my >= by && my < by + 16) {
				if (button == 1) {
					layerVisible[l] = !layerVisible[l];
					canvasDirty = true;
				} else {
					activeLayer = l;
				}
				return true;
			}
		}
		return false;
	}

	private boolean handleSvClick(double mx, double my) {
		int sx = leftPos + SV_X;
		int sy = topPos + SV_Y;
		if (!draggingSv && (mx < sx || mx >= sx + SV_W || my < sy || my >= sy + SV_H)) {
			return false;
		}
		sat = Mth.clamp((float) ((mx - sx) / (SV_W - 1)), 0.0f, 1.0f);
		val = Mth.clamp(1.0f - (float) ((my - sy) / (SV_H - 1)), 0.0f, 1.0f);
		activeColor = hsvToRgb(hue, sat, val);
		syncHexBox();
		return true;
	}

	private boolean handleHueClick(double mx, double my) {
		int hx = leftPos + HUE_X;
		int hy = topPos + HUE_Y;
		if (!draggingHue && (mx < hx || mx >= hx + HUE_W || my < hy || my >= hy + HUE_H)) {
			return false;
		}
		hue = Mth.clamp((float) ((my - hy) / (HUE_H - 1)), 0.0f, 1.0f);
		refreshSvTexture();
		activeColor = hsvToRgb(hue, sat, val);
		syncHexBox();
		return true;
	}

	private boolean handleSwatchClick(double mx, double my, int button) {
		int[] palette = customPalettes[activePaletteIndex];
		for (int i = 0; i < palette.length; i++) {
			int col = i % 8;
			int row = i / 8;
			int x = leftPos + SWATCH_X + col * SWATCH_STEP;
			int y = topPos + SWATCH_Y + row * (SWATCH_SIZE + 2);
			if (mx >= x && mx < x + SWATCH_SIZE && my >= y && my < y + SWATCH_SIZE) {
				if (button == 1) {
					ua.smokedev1.endlesspaintings.client.config.ClientPaletteStorage.setSwatch(activePaletteIndex, i, activeColor);
				} else {
					setActiveColorFromRgb(palette[i]);
				}
				return true;
			}
		}
		return false;
	}

	private void pickColorFromCanvas(int px, int py) {
		flattenLayers();
		setActiveColorFromRgb(pixels[py * canvasW + px]);
		if (activeTool == Tool.EYEDROPPER) {
			activeTool = Tool.BRUSH;
		}
	}

	private void setActiveColorFromRgb(int rgb) {
		this.activeColor = 0xFF000000 | (rgb & 0x00FFFFFF);
		float[] hsv = rgbToHsv(this.activeColor);
		this.hue = hsv[0];
		this.sat = hsv[1];
		this.val = hsv[2];
		refreshSvTexture();
		syncHexBox();
	}

	// --- Rendering ---

	@Override
	public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
		uploadCanvasIfDirty();
		super.render(guiGraphics, mouseX, mouseY, partialTick);
		renderTooltip(guiGraphics, mouseX, mouseY);
		renderStudioTooltips(guiGraphics, mouseX, mouseY);
	}

	@Override
	protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
		int x = this.leftPos;
		int y = this.topPos;

		// 1. Hanging Paint Bucket side-widget on the left of the Easel + Main Studio GUI texture
		int bwx = x + BUCKET_OFFSET_X;
		int bwy = y + BUCKET_OFFSET_Y;
		g.blit(BUCKET_WIDGET_TEX, bwx, bwy, 0, 0, BUCKET_W, BUCKET_H, BUCKET_W, BUCKET_H);
		// Live paint level bar inside the bucket widget's brass sight-gauge (x=11..30, y=50..54 relative to widget)
		boolean infPaint = isInfinitePaint();
		float bucketFrac = infPaint ? 1.0F : Mth.clamp((float) getAvailablePaint() / (float) menu.getMaxPaint(), 0.0F, 1.0F);
		boolean alert = !infPaint && (outOfPaintTicks > 0 && (outOfPaintTicks / 5) % 2 == 0);
		if (alert) {
			g.renderOutline(bwx + 10, bwy + 49, 21, 6, 0xFFE65C4C);
		}
		int bFillW = Math.round(19.0F * bucketFrac);
		if (bFillW > 0) {
			int bTop = infPaint ? 0xFFF2D47E : (bucketFrac < 0.15F ? 0xFFE0644A : 0xFF6CC47C);
			int bBot = infPaint ? 0xFFC49434 : (bucketFrac < 0.15F ? 0xFFA63A28 : 0xFF3E8C52);
			g.fillGradient(bwx + 11, bwy + 50, bwx + 11 + bFillW, bwy + 54, bTop, bBot);
		}

		g.blit(STUDIO_GUI_TEX, x, y, 0, 0, GUI_W, GUI_H, GUI_W, GUI_H);

		// 1b. Ghost Paint Bucket icon inside empty side Paint Slot (-28, 46)
		var paintSlot = this.menu.getSlot(EaselMenu.SLOT_PAINT);
		if (!paintSlot.hasItem()) {
			int px = x + paintSlot.x;
			int py = y + paintSlot.y;
			g.renderFakeItem(GHOST_PAINT_BUCKET, px, py);
			g.pose().pushPose();
			g.pose().translate(0.0F, 0.0F, 200.0F);
			g.fill(px, py, px + 16, py + 16, 0x99B09E86);
			g.pose().popPose();
		}

		// 2. Bottom-left active color badge, canvas info & 2x2 image-editing buttons
		drawColorPreviewWell(g, x + 12, y + 155);
		String dimLabel = canvasW + "×" + canvasH;
		AtelierWidgets.drawFittedText(g, this.font, Component.literal(dimLabel), x + 50, y + 160, 34, 0xFF3E2716, false);
		AtelierWidgets.drawFittedText(g, this.font, Component.literal(Math.round(zoom * 100) + "%"), x + 50, y + 171, 34, 0xFF7A5D40, false);
		renderTransformButtons(g, x, y, mouseX, mouseY);

		// 3. Left Tool Rail (2x5 handcrafted icon buttons)
		renderToolButtons(g, x, y, mouseX, mouseY);

		// 4. Central Interactive Paint Canvas inside the textured oak gallery frame
		renderCanvasViewport(g, x, y, mouseX, mouseY);

		// 5. Right Inspector (either Color/Create or Access Control)
		if (showAccessPanel) {
			renderAccessPanelBg(g, x, y);
		} else {
			renderColorAndCreateBg(g, x, y);
		}

		// 6. Bottom-right Pro Studio panel: recessed tray + 3 Layer pills + HEX input well
		AtelierWidgets.drawTrayPanel(g, x + 239, y + 148, 67, 78);
		renderLayerPills(g, x, y, mouseX, mouseY);
		AtelierWidgets.drawInputWell(g, x + 242, y + 189, 62, 15, hexBox != null && hexBox.isFocused());
	}

	private void renderPaintGauge(GuiGraphics g, int gx, int gy, int gw, int gh) {
		boolean infinite = isInfinitePaint();
		int paint = getAvailablePaint();
		int max = menu.getMaxPaint();
		float frac = infinite ? 1.0F : Mth.clamp((float) paint / (float) max, 0.0F, 1.0F);
		boolean alert = !infinite && (outOfPaintTicks > 0 && (outOfPaintTicks / 5) % 2 == 0);

		int border = alert ? 0xFFE65C4C : 0xFFC49A48;
		g.fill(gx, gy, gx + gw, gy + gh, border);
		g.fill(gx + 1, gy + 1, gx + gw - 1, gy + gh - 1, 0xFF2B1C12);

		int innerW = gw - 2;
		int fillW = Math.round(innerW * frac);
		if (fillW > 0) {
			int topC = infinite ? 0xFFF2D47E : (frac < 0.15F ? 0xFFE0644A : 0xFF6CC47C);
			int botC = infinite ? 0xFFC49434 : (frac < 0.15F ? 0xFFA63A28 : 0xFF3E8C52);
			g.fillGradient(gx + 1, gy + 1, gx + 1 + fillW, gy + gh - 1, topC, botC);
		}

		String label = infinite ? "∞" : (paint + " px");
		AtelierWidgets.drawFittedText(g, this.font, Component.literal(label),
				gx + gw / 2, gy + gh / 2, gw - 6, alert ? 0xFFFFD8D0 : 0xFFFFF8EC, true);
	}

	private void renderLayerPills(GuiGraphics g, int lx, int ty, int mouseX, int mouseY) {
		for (int l = 0; l < LAYER_COUNT; l++) {
			int bx = lx + 242 + l * 21;
			int by = ty + 152;
			boolean active = (l == activeLayer);
			boolean visible = layerVisible[l];
			boolean hovered = mouseX >= bx && mouseX < bx + 20 && mouseY >= by && mouseY < by + 16;

			AtelierWidgets.Style st = !visible
					? AtelierWidgets.Style.HIDDEN_LAYER
					: (active ? AtelierWidgets.Style.GOLD_ACTIVE : (hovered ? AtelierWidgets.Style.PARCHMENT_HOVER : AtelierWidgets.Style.PARCHMENT));
			AtelierWidgets.drawButton(g, bx, by, 20, 16, st);

			Component lbl = AtelierWidgets.styled("L" + (l + 1));
			int tw = this.font.width(lbl);
			g.drawString(this.font, lbl, bx + (20 - tw) / 2, by + 4, st.textColor, st.textShadow);
		}
	}

	@Override
	protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
		g.drawString(this.font, AtelierWidgets.styled(this.title), this.titleLabelX, this.titleLabelY, 0xFFFFF6E6, true);
		// Subtle golden privacy badge in header bar
		EaselBlockEntity be = getEaselBlockEntity();
		if (be != null) {
			Component modeComp = AtelierWidgets.styled(Component.translatable(be.getAccessMode().translationKey()));
			g.drawString(this.font, modeComp, 88, 6, 0xFFF2D488, true);
		}
	}

	private void renderToolButtons(GuiGraphics g, int lx, int ty, int mouseX, int mouseY) {
		Tool[] tools = Tool.values();
		for (int i = 0; i < 10; i++) {
			int col = i % 2;
			int row = i / 2;
			int bx = lx + 32 + col * 25;
			int by = ty + 18 + row * 17;
			boolean active = (i < tools.length) ? (activeTool == tools[i]) : shapeFilled;
			boolean hovered = mouseX >= bx && mouseX < bx + 24 && mouseY >= by && mouseY < by + 15;

			AtelierWidgets.Style st = active
					? AtelierWidgets.Style.GOLD_ACTIVE
					: (hovered ? AtelierWidgets.Style.PARCHMENT_HOVER : AtelierWidgets.Style.PARCHMENT);
			AtelierWidgets.drawButton(g, bx, by, 24, 15, st);

			if (i == 9 && !shapeFilled) {
				// Hollow dark-walnut/gold outline icon when shape fill is OFF
				g.renderOutline(bx + 7, by + 3, 10, 9, 0xFF7D5422);
			} else {
				g.blit(PAINT_ICONS, bx + 6, by + 2, i * 12, 0, 12, 12, ICON_ATLAS_W, ICON_ATLAS_H);
			}
		}
	}

	private void renderTransformButtons(GuiGraphics g, int lx, int ty, int mouseX, int mouseY) {
		boolean enabled = menu.hasInputCanvas();
		for (int i = 0; i < 4; i++) {
			int col = i % 2;
			int row = i / 2;
			int bx = lx + 12 + col * 26;
			int by = ty + 184 + row * 18;
			boolean hovered = enabled && mouseX >= bx && mouseX < bx + 24 && mouseY >= by && mouseY < by + 16;

			AtelierWidgets.Style st = !enabled
					? AtelierWidgets.Style.DISABLED
					: (hovered ? AtelierWidgets.Style.PARCHMENT_HOVER : AtelierWidgets.Style.PARCHMENT);
			AtelierWidgets.drawButton(g, bx, by, 24, 16, st);
			g.blit(PAINT_ICONS, bx + 6, by + 2, (10 + i) * 12, 0, 12, 12, ICON_ATLAS_W, ICON_ATLAS_H);
		}
	}

	private void renderCanvasViewport(GuiGraphics g, int lx, int ty, int mouseX, int mouseY) {
		int vx = lx + VIEW_X;
		int vy = ty + VIEW_Y;
		g.enableScissor(vx, vy, vx + VIEW_SIZE, vy + VIEW_SIZE);

		float[] r = getCanvasDrawRect();
		int dx = Math.round(r[0]);
		int dy = Math.round(r[1]);
		int dw = Math.round(r[2]);
		int dh = Math.round(r[3]);

		if (canvasTextureId != null) {
			g.blit(canvasTextureId, dx, dy, dw, dh, 0.0f, 0.0f, canvasW, canvasH, canvasW, canvasH);
		}

		// Subtle pixel grid when zoomed >= 3x
		if (zoom >= 3.0f && r[4] >= 4.0f) {
			int gridColor = 0x26000000;
			for (int px = 1; px < canvasW; px++) {
				int gx = Math.round(r[0] + px * r[4]);
				if (gx >= vx && gx < vx + VIEW_SIZE) {
					g.fill(gx, Math.max(vy, dy), gx + 1, Math.min(vy + VIEW_SIZE, dy + dh), gridColor);
				}
			}
			for (int py = 1; py < canvasH; py++) {
				int gy = Math.round(r[1] + py * r[4]);
				if (gy >= vy && gy < vy + VIEW_SIZE) {
					g.fill(Math.max(vx, dx), gy, Math.min(vx + VIEW_SIZE, dx + dw), gy + 1, gridColor);
				}
			}
		}

		// Symmetry guide axis lines when enabled
		if (symmetryMode != 0) {
			int symColor = 0x88EED07A;
			if (symmetryMode == 1 || symmetryMode == 3) {
				int midX = Math.round(r[0] + r[2] * 0.5f);
				g.fill(midX, Math.max(vy, dy), midX + 1, Math.min(vy + VIEW_SIZE, dy + dh), symColor);
			}
			if (symmetryMode == 2 || symmetryMode == 3) {
				int midY = Math.round(r[1] + r[3] * 0.5f);
				g.fill(Math.max(vx, dx), midY, Math.min(vx + VIEW_SIZE, dx + dw), midY + 1, symColor);
			}
		}

		// Live shape preview while dragging
		if (paintingStroke && (activeTool == Tool.LINE || activeTool == Tool.RECT || activeTool == Tool.CIRCLE)) {
			renderShapePreview(g, r);
		}

		// Hover pixel cursor (only when a canvas is present)
		if (menu.hasInputCanvas() && isInsideViewport(mouseX, mouseY)) {
			int[] p = screenToCanvasPixel(mouseX, mouseY);
			if (p != null) {
				int size = (activeTool == Tool.BRUSH || activeTool == Tool.ERASER) ? BRUSH_SIZES[brushSizeIndex] : 1;
				int half = (size - 1) / 2;
				int cx0 = Math.round(r[0] + (p[0] - half) * r[4]);
				int cy0 = Math.round(r[1] + (p[1] - half) * r[4]);
				int cx1 = Math.max(cx0 + 1, Math.round(r[0] + (p[0] - half + size) * r[4]));
				int cy1 = Math.max(cy0 + 1, Math.round(r[1] + (p[1] - half + size) * r[4]));
				g.renderOutline(cx0, cy0, cx1 - cx0, cy1 - cy0, 0xCCFFFFFF);
			}
		}

		// Locked parchment overlay when no Blank Canvas is in the input slot
		if (!menu.hasInputCanvas()) {
			g.fill(vx, vy, vx + VIEW_SIZE, vy + VIEW_SIZE, 0xCCDECDB2);
			Component prompt = AtelierWidgets.styled(Component.translatable("gui.endless_paintings.place_canvas"));
			List<net.minecraft.util.FormattedCharSequence> lines = this.font.split(prompt, VIEW_SIZE - 12);
			int totalH = lines.size() * 10;
			int startY = vy + (VIEW_SIZE - totalH) / 2;
			for (int i = 0; i < lines.size(); i++) {
				int lw = this.font.width(lines.get(i));
				g.drawString(this.font, lines.get(i), vx + (VIEW_SIZE - lw) / 2, startY + i * 10, 0xFF5A3D22, false);
			}
		}

		g.disableScissor();
	}

	private void renderShapePreview(GuiGraphics g, float[] r) {
		int x0 = Math.round(r[0] + shapeStartX * r[4]);
		int y0 = Math.round(r[1] + shapeStartY * r[4]);
		int x1 = Math.round(r[0] + shapeCurrX * r[4]);
		int y1 = Math.round(r[1] + shapeCurrY * r[4]);
		int pxSize = Math.max(1, Math.round(r[4]));
		int previewColor = (activeColor & 0x00FFFFFF) | 0xAA000000;
		if (activeTool == Tool.RECT) {
			int minX = Math.min(x0, x1);
			int maxX = Math.max(x0, x1) + pxSize;
			int minY = Math.min(y0, y1);
			int maxY = Math.max(y0, y1) + pxSize;
			if (shapeFilled) {
				g.fill(minX, minY, maxX, maxY, previewColor);
			} else {
				g.renderOutline(minX, minY, Math.max(1, maxX - minX), Math.max(1, maxY - minY), 0xFFFFFFFF);
			}
		} else if (activeTool == Tool.CIRCLE) {
			int minPx = Math.min(shapeStartX, shapeCurrX);
			int maxPx = Math.max(shapeStartX, shapeCurrX);
			int minPy = Math.min(shapeStartY, shapeCurrY);
			int maxPy = Math.max(shapeStartY, shapeCurrY);
			double cx = (minPx + maxPx) * 0.5;
			double cy = (minPy + maxPy) * 0.5;
			if (shapeFilled) {
				double rx = (maxPx - minPx) * 0.5 + 0.35;
				double ry = (maxPy - minPy) * 0.5 + 0.35;
				for (int py = minPy; py <= maxPy; py++) {
					double ny = (py - cy) / ry;
					double rem = 1.0 - ny * ny;
					if (rem < 0.0) continue;
					double dx = rx * Math.sqrt(rem);
					int lx = (int) Math.ceil(cx - dx);
					int rxEnd = (int) Math.floor(cx + dx);
					if (lx <= rxEnd) {
						int sx0 = Math.round(r[0] + lx * r[4]);
						int sx1 = Math.round(r[0] + (rxEnd + 1) * r[4]);
						int sy0 = Math.round(r[1] + py * r[4]);
						int sy1 = Math.max(sy0 + 1, Math.round(r[1] + (py + 1) * r[4]));
						g.fill(sx0, sy0, Math.max(sx0 + 1, sx1), sy1, previewColor);
					}
				}
			} else {
				double rx = Math.max(0.5, (maxPx - minPx) * 0.5);
				double ry = Math.max(0.5, (maxPy - minPy) * 0.5);
				int steps = Math.max(32, (int) (Math.PI * 2.0 * Math.max(rx, ry) * 2.0));
				for (int i = 0; i < steps; i++) {
					double a = (i / (double) steps) * Math.PI * 2.0;
					int px = (int) Math.round(cx + Math.cos(a) * rx);
					int py = (int) Math.round(cy + Math.sin(a) * ry);
					int sx = Math.round(r[0] + px * r[4]);
					int sy = Math.round(r[1] + py * r[4]);
					g.fill(sx, sy, sx + pxSize, sy + pxSize, 0xCCFFFFFF);
				}
			}
		} else if (activeTool == Tool.LINE) {
			int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
			for (int i = 0; i <= steps; i += 2) {
				int px = x0 + (x1 - x0) * i / steps;
				int py = y0 + (y1 - y0) * i / steps;
				g.fill(px, py, px + 2, py + 2, 0xFFFFFFFF);
			}
		}
	}

	private void renderColorAndCreateBg(GuiGraphics g, int lx, int ty) {
		// SV Square
		int sx = lx + SV_X;
		int sy = ty + SV_Y;
		g.fill(sx - 1, sy - 1, sx + SV_W + 1, sy + SV_H + 1, 0xFF4A331E);
		if (svTextureId != null) {
			g.blit(svTextureId, sx, sy, SV_W, SV_H, 0.0f, 0.0f, SV_W, SV_H, SV_W, SV_H);
		}
		int cx = sx + Math.round(sat * (SV_W - 1));
		int cy = sy + Math.round((1.0f - val) * (SV_H - 1));
		g.renderOutline(cx - 2, cy - 2, 5, 5, 0xFFFFFFFF);
		g.renderOutline(cx - 3, cy - 3, 7, 7, 0xFF221A15);

		// Hue Bar
		int hx = lx + HUE_X;
		int hy = ty + HUE_Y;
		g.fill(hx - 1, hy - 1, hx + HUE_W + 1, hy + HUE_H + 1, 0xFF4A331E);
		if (hueTextureId != null) {
			g.blit(hueTextureId, hx, hy, HUE_W, HUE_H, 0.0f, 0.0f, HUE_W, HUE_H, HUE_W, HUE_H);
		}
		int hyMarker = hy + Math.round(hue * (HUE_H - 1));
		g.fill(hx - 1, hyMarker - 1, hx + HUE_W + 1, hyMarker + 2, 0xFFFFFFFF);
		g.fill(hx, hyMarker, hx + HUE_W, hyMarker + 1, 0xFF221A15);

		// 16 Custom Palette Swatches (Left-click = pick, Right-click = save active color!)
		int[] palette = customPalettes[activePaletteIndex];
		for (int i = 0; i < palette.length; i++) {
			int col = i % 8;
			int row = i / 8;
			int px = lx + SWATCH_X + col * SWATCH_STEP;
			int py = ty + SWATCH_Y + row * (SWATCH_SIZE + 2);
			int c = palette[i];
			int border = (c == activeColor) ? 0xFFEED07A : 0xFF4A331E;
			g.fill(px - 1, py - 1, px + SWATCH_SIZE + 1, py + SWATCH_SIZE + 1, border);
			g.fill(px, py, px + SWATCH_SIZE, py + SWATCH_SIZE, c);
			g.fill(px + 1, py + 1, px + SWATCH_SIZE - 2, py + 2, 0x33FFFFFF);
		}

		// Recessed walnut well for Title EditBox
		AtelierWidgets.drawInputWell(g, lx + 216, ty + 97, 86, 16, titleBox != null && titleBox.isFocused());
		if (titleBox != null && titleBox.getValue().isEmpty() && !titleBox.isFocused()) {
			g.enableScissor(lx + 218, ty + 98, lx + 300, ty + 112);
			g.drawString(this.font, AtelierWidgets.styled(Component.translatable("gui.endless_paintings.title_label")), lx + 219, ty + 101, 0xFFB09A82, false);
			g.disableScissor();
		}
	}

	private void renderAccessPanelBg(GuiGraphics g, int lx, int ty) {
		EaselBlockEntity be = getEaselBlockEntity();
		List<EaselBlockEntity.TrustedPlayer> trusted = be != null ? be.getTrustedPlayers() : List.of();

		g.drawString(this.font, Component.translatable("gui.endless_paintings.access"), lx + 216, ty + 41, 0xFF5A402A, false);

		// Trusted player rows (up to 3)
		for (int i = 0; i < EaselBlockEntity.MAX_TRUSTED_PLAYERS; i++) {
			int ry = ty + 52 + i * 14;
			g.fill(lx + 216, ry, lx + 284, ry + 12, 0xFFCCB89B);
			g.renderOutline(lx + 216, ry, 68, 12, 0xFF8C633B);
			if (i < trusted.size()) {
				String name = trusted.get(i).name();
				g.enableScissor(lx + 218, ry + 1, lx + 282, ry + 11);
				g.drawString(this.font, name, lx + 219, ry + 2, 0xFF3B2818, false);
				g.disableScissor();
			} else {
				g.drawString(this.font, "—", lx + 247, ry + 2, 0xFF9C846B, false);
			}
		}

		// Input well for adding trusted player
		drawInputWell(g, lx + 216, ty + 97, 86, 16);
		if (trustedNameBox != null && trustedNameBox.getValue().isEmpty() && !trustedNameBox.isFocused()) {
			g.enableScissor(lx + 218, ty + 98, lx + 300, ty + 112);
			g.drawString(this.font, Component.translatable("gui.endless_paintings.player_name"), lx + 219, ty + 101, 0xFF9C846B, false);
			g.disableScissor();
		}
	}

	private void renderStudioTooltips(GuiGraphics g, int mouseX, int mouseY) {
		// Side Paint Bucket widget sight-gauge tooltip
		int bwx = leftPos + BUCKET_OFFSET_X;
		int bwy = topPos + BUCKET_OFFSET_Y;
		if (mouseX >= bwx + 8 && mouseX < bwx + 33 && mouseY >= bwy + 48 && mouseY < bwy + 57) {
			if (isInfinitePaint()) {
				g.renderTooltip(this.font, Component.translatable("gui.endless_paintings.paint_gauge_infinite"), mouseX, mouseY);
			} else {
				g.renderTooltip(this.font, List.of(
						Component.translatable("gui.endless_paintings.paint_gauge", getAvailablePaint(), menu.getMaxPaint()),
						Component.translatable("gui.endless_paintings.paint_gauge_hint").withStyle(net.minecraft.ChatFormatting.GRAY)
				), java.util.Optional.empty(), mouseX, mouseY);
			}
			return;
		}
		// Empty Paint Slot hover tooltip
		if (this.menu.getCarried().isEmpty() && this.hoveredSlot != null
				&& this.hoveredSlot.index == EaselMenu.SLOT_PAINT && !this.hoveredSlot.hasItem()) {
			g.renderTooltip(this.font, Component.translatable("gui.endless_paintings.easel.slot_paint"), mouseX, mouseY);
			return;
		}

		Tool[] tools = Tool.values();
		for (int i = 0; i < 10; i++) {
			int col = i % 2;
			int row = i / 2;
			int bx = leftPos + 32 + col * 25;
			int by = topPos + 18 + row * 17;
			if (mouseX >= bx && mouseX < bx + 24 && mouseY >= by && mouseY < by + 15) {
				if (i < tools.length) {
					g.renderTooltip(this.font, Component.translatable(tools[i].langKey), mouseX, mouseY);
				} else {
					g.renderTooltip(this.font, Component.translatable(shapeFilled
							? "gui.endless_paintings.shape_fill_on"
							: "gui.endless_paintings.shape_fill_off"), mouseX, mouseY);
				}
				return;
			}
		}

		String[] editKeys = {
				"gui.endless_paintings.edit.flip_h",
				"gui.endless_paintings.edit.flip_v",
				"gui.endless_paintings.edit.rotate",
				"gui.endless_paintings.edit.smooth"
		};
		for (int i = 0; i < 4; i++) {
			int col = i % 2;
			int row = i / 2;
			int bx = leftPos + 12 + col * 26;
			int by = topPos + 184 + row * 18;
			if (mouseX >= bx && mouseX < bx + 24 && mouseY >= by && mouseY < by + 16) {
				g.renderTooltip(this.font, Component.translatable(editKeys[i]), mouseX, mouseY);
				return;
			}
		}

		if (undoButton != null && undoButton.isHovered()) {
			g.renderTooltip(this.font, Component.translatable("gui.endless_paintings.undo"), mouseX, mouseY);
			return;
		}
		if (redoButton != null && redoButton.isHovered()) {
			g.renderTooltip(this.font, Component.translatable("gui.endless_paintings.redo"), mouseX, mouseY);
			return;
		}
		if (zoomResetButton != null && zoomResetButton.isHovered()) {
			g.renderTooltip(this.font, Component.translatable("gui.endless_paintings.reset_zoom"), mouseX, mouseY);
			return;
		}

		if (!showAccessPanel && createButton != null && !createButton.active && createButton.isHovered()) {
			g.renderTooltip(this.font, Component.translatable("gui.endless_paintings.place_canvas"), mouseX, mouseY);
		}
	}

	// --- Drawing Helpers ---

	private static void drawInputWell(GuiGraphics g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, 0xFF3E2918);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF563B24);
	}

	private void drawColorPreviewWell(GuiGraphics g, int x, int y) {
		g.fill(x, y, x + 20, y + 20, 0xFF5C4026);
		g.fill(x + 1, y + 1, x + 19, y + 19, 0xFFE8C872);
		g.fill(x + 2, y + 2, x + 18, y + 18, activeColor);
	}

	// --- Color Math ---

	private static int argbToAbgr(int argb) {
		int a = (argb >>> 24) & 0xFF;
		int r = (argb >>> 16) & 0xFF;
		int g = (argb >>> 8) & 0xFF;
		int b = argb & 0xFF;
		return (a << 24) | (b << 16) | (g << 8) | r;
	}

	private static int hsvToRgb(float h, float s, float v) {
		float c = v * s;
		float hp = (h * 6.0f) % 6.0f;
		float x = c * (1.0f - Math.abs(hp % 2.0f - 1.0f));
		float r = 0, g = 0, b = 0;
		if (hp < 1) {
			r = c; g = x;
		} else if (hp < 2) {
			r = x; g = c;
		} else if (hp < 3) {
			g = c; b = x;
		} else if (hp < 4) {
			g = x; b = c;
		} else if (hp < 5) {
			r = x; b = c;
		} else {
			r = c; b = x;
		}
		float m = v - c;
		int ri = Mth.clamp(Math.round((r + m) * 255.0f), 0, 255);
		int gi = Mth.clamp(Math.round((g + m) * 255.0f), 0, 255);
		int bi = Mth.clamp(Math.round((b + m) * 255.0f), 0, 255);
		return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
	}

	private static float[] rgbToHsv(int argb) {
		float r = ((argb >> 16) & 0xFF) / 255.0f;
		float g = ((argb >> 8) & 0xFF) / 255.0f;
		float b = (argb & 0xFF) / 255.0f;
		float max = Math.max(r, Math.max(g, b));
		float min = Math.min(r, Math.min(g, b));
		float d = max - min;
		float h = 0.0f;
		if (d > 1e-5f) {
			if (max == r) h = ((g - b) / d) % 6.0f;
			else if (max == g) h = (b - r) / d + 2.0f;
			else h = (r - g) / d + 4.0f;
			h /= 6.0f;
			if (h < 0.0f) h += 1.0f;
		}
		float s = max > 1e-5f ? (d / max) : 0.0f;
		return new float[]{h, s, max};
	}

	/**
	 * Handcrafted warm oak button matching the Easel Studio palette (replaces vanilla grey stone buttons).
	 */
	private final class OakButton extends Button {
		private final int iconIndex;
		private final boolean headerStyle;
		private final boolean primaryStyle;

		OakButton(int x, int y, int width, int height, Component message, OnPress onPress) {
			this(x, y, width, height, message, onPress, -1, false, false);
		}

		OakButton(int x, int y, int width, int height, Component message, OnPress onPress, int iconIndex) {
			this(x, y, width, height, message, onPress, iconIndex, false, false);
		}

		OakButton(int x, int y, int width, int height, Component message, OnPress onPress, int iconIndex, boolean headerStyle, boolean primaryStyle) {
			super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
			this.iconIndex = iconIndex;
			this.headerStyle = headerStyle;
			this.primaryStyle = primaryStyle;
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
			} else if (headerStyle) {
				st = hovered ? AtelierWidgets.Style.HEADER_HOVER : AtelierWidgets.Style.HEADER;
			} else if (primaryStyle) {
				st = hovered ? AtelierWidgets.Style.PRIMARY_HOVER : AtelierWidgets.Style.PRIMARY;
			} else {
				st = hovered ? AtelierWidgets.Style.PARCHMENT_HOVER : AtelierWidgets.Style.PARCHMENT;
			}

			AtelierWidgets.drawButton(g, x, y, w, h, st);

			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			String labelStr = getMessage().getString();
			boolean hasText = !labelStr.isEmpty();
			if (iconIndex >= 0 && !hasText) {
				int ix = x + (w - 12) / 2;
				int iy = y + (h - 12) / 2;
				g.blit(PAINT_ICONS, ix, iy, iconIndex * 12, 0, 12, 12, ICON_ATLAS_W, ICON_ATLAS_H);
			} else if (iconIndex >= 0) {
				int tw = font.width(getMessage());
				int maxTextW = w - 18;
				int drawW = Math.min(tw, maxTextW);
				int totalW = 12 + 2 + drawW;
				int startX = x + Math.max(2, (w - totalW) / 2);
				int iy = y + (h - 12) / 2;
				g.blit(PAINT_ICONS, startX, iy, iconIndex * 12, 0, 12, 12, ICON_ATLAS_W, ICON_ATLAS_H);
				AtelierWidgets.drawFittedText(g, font, getMessage(), startX + 14 + drawW / 2, y + h / 2, maxTextW, st.textColor, st.textShadow);
			} else {
				AtelierWidgets.drawFittedText(g, font, getMessage(), x + w / 2, y + h / 2, w - 6, st.textColor, st.textShadow);
			}
			g.disableScissor();
		}
	}
}
