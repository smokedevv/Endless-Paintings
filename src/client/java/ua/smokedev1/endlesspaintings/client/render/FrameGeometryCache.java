package ua.smokedev1.endlesspaintings.client.render;

import ua.smokedev1.endlesspaintings.client.config.ClientConfig.OrnamentOverlapMode;
import ua.smokedev1.endlesspaintings.entity.CustomPaintingEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-allocation geometry & UV cache for the 3-layer, 3-scale-tier modular frame renderer.
 * Keyed by (wBlocks, hBlocks, ornamentOverlapMode). Built once per combination and reused across frames.
 *
 * Sheet layout: 256x128 standalone PNG (32 px/block, 128 KB VRAM per style = 1.0 MB total for 8 styles):
 * - SMALL tier  (minDim == 1: 1x1, 2x1, 1x2, 3x1): 10x10 corners (0.3125 blk), 8x6 edge strips -> >= 78% clean canvas
 * - MEDIUM tier (minDim == 2: 2x2, 3x2, 2x3, 4x2, 2x4): 16x16 corners (0.5 blk), 32x12 center, 16x10 fillers
 * - LARGE tier  (minDim >= 3: 3x3, 4x3, 4x4): 24x24 corners (0.75 blk), 48x18 center (1.5 blk), 16x12 fillers
 *
 * Coordinate convention (matches CustomPaintingRenderer after 180 - yRot):
 * - +X = viewer's left, -X = viewer's right
 * - +Y = up, -Y = down
 * - -Z = outward toward viewer, +Z = into wall
 */
public final class FrameGeometryCache {
	public static final float SHEET_W = 256.0F;
	public static final float SHEET_H = 128.0F;
	public static final float HALF_DEPTH = CustomPaintingEntity.DEPTH * 0.5F;          // 0.03125f
	public static final float BORDER_WIDTH = 0.0625F;                                  // 2 px at 32 px/block
	public static final float BORDER_PROTRUSION = CustomPaintingEntity.FRAME_PROTRUSION; // 0.028f
	// Layer C floats cleanly on the 2nd 3D depth plane flush with the front of the 3D frame bar (clear parallax relief above canvas!)
	public static final float ORNAMENT_Z_OFFSET = BORDER_PROTRUSION + 0.002F;            // 0.030f in front of canvas

	/**
	 * Immutable quad record flattened into float[] for zero-allocation rendering.
	 * Stride = 23 floats per quad:
	 * [x0, y0, z0, u0, v0,  x1, y1, z1, u1, v1,  x2, y2, z2, u2, v2,  x3, y3, z3, u3, v3,  nx, ny, nz]
	 */
	public static final int FLOATS_PER_QUAD = 23;

	public enum ScaleTier {
		SMALL,  // min(w, h) == 1
		MEDIUM, // min(w, h) == 2
		LARGE   // min(w, h) >= 3
	}

	public record CachedFrameMesh(float[] borderQuads, float[] ornamentQuads, ScaleTier tier) {
		public int borderQuadCount() {
			return borderQuads.length / FLOATS_PER_QUAD;
		}

		public int ornamentQuadCount() {
			return ornamentQuads.length / FLOATS_PER_QUAD;
		}
	}

	private record CacheKey(int wBlocks, int hBlocks, OrnamentOverlapMode mode) {
	}

	private static final Map<CacheKey, CachedFrameMesh> CACHE = new ConcurrentHashMap<>();

	private FrameGeometryCache() {
	}

	public static ScaleTier tierFor(int wBlocks, int hBlocks) {
		int minDim = Math.min(wBlocks, hBlocks);
		if (minDim <= 1) return ScaleTier.SMALL;
		if (minDim == 2) return ScaleTier.MEDIUM;
		return ScaleTier.LARGE;
	}

	public static CachedFrameMesh get(int wBlocks, int hBlocks, OrnamentOverlapMode mode) {
		int w = Math.max(1, Math.min(4, wBlocks));
		int h = Math.max(1, Math.min(4, hBlocks));
		OrnamentOverlapMode safeMode = mode != null ? mode : OrnamentOverlapMode.FULL;
		return CACHE.computeIfAbsent(new CacheKey(w, h, safeMode), k -> buildMesh(k.wBlocks(), k.hBlocks(), k.mode()));
	}

	public static void clear() {
		CACHE.clear();
	}

	private static CachedFrameMesh buildMesh(int wBlocks, int hBlocks, OrnamentOverlapMode mode) {
		List<Float> border = new ArrayList<>(24 * FLOATS_PER_QUAD);
		List<Float> ornament = new ArrayList<>(24 * FLOATS_PER_QUAD);
		ScaleTier tier = tierFor(wBlocks, hBlocks);

		float halfW = wBlocks * 0.5F;
		float halfH = hBlocks * 0.5F;
		float zFront = -HALF_DEPTH - BORDER_PROTRUSION;
		float zBack = HALF_DEPTH;

		// Layer B: Thin 3D frame border bars (tiled per 1.0 block, separate UVs for front/outer/inner faces)
		buildBorderBars(border, halfW, halfH, wBlocks, hBlocks, zFront, zBack);

		// Layer C: 3-tier modular ornament overlay quads (32 px/block, zero seams across all sizes)
		if (mode != OrnamentOverlapMode.OFF) {
			float zOrn = -HALF_DEPTH - ORNAMENT_Z_OFFSET;
			boolean clipToBorder = (mode == OrnamentOverlapMode.BORDER_ONLY);
			buildModularOrnament(ornament, halfW, halfH, wBlocks, hBlocks, tier, zOrn, clipToBorder);
		}

		return new CachedFrameMesh(toArray(border), toArray(ornament), tier);
	}

	private static void buildBorderBars(List<Float> out, float halfW, float halfH, int wBlocks, int hBlocks, float zFront, float zBack) {
		float b = BORDER_WIDTH;
		// Sheet region BorderStrip: (0..32, 0..16)
		float u0 = 0.0F;
		float u1 = 32.0F / SHEET_W;
		float vFront0 = 0.0F, vFront1 = 4.0F / SHEET_H;
		float vOuter0 = 4.0F / SHEET_H, vOuter1 = 8.0F / SHEET_H;
		float vInner0 = 8.0F / SHEET_H, vInner1 = 12.0F / SHEET_H;

		// Top bar
		for (int i = 0; i < wBlocks; i++) {
			float xLeft = halfW - i;
			float xRight = halfW - (i + 1);
			addOutwardQuad(out, xRight, xLeft, halfH - b, halfH, zFront, u0, u1, vFront0, vFront1);
			addQuad(out,
					xRight, halfH, zFront, u1, vOuter0,
					xRight, halfH, zBack, u1, vOuter1,
					xLeft, halfH, zBack, u0, vOuter1,
					xLeft, halfH, zFront, u0, vOuter0,
					0, 1, 0);
			addQuad(out,
					xRight, halfH - b, zBack, u1, vInner1,
					xRight, halfH - b, zFront, u1, vInner0,
					xLeft, halfH - b, zFront, u0, vInner0,
					xLeft, halfH - b, zBack, u0, vInner1,
					0, -1, 0);
		}

		// Bottom bar
		for (int i = 0; i < wBlocks; i++) {
			float xLeft = halfW - i;
			float xRight = halfW - (i + 1);
			addOutwardQuad(out, xRight, xLeft, -halfH, -halfH + b, zFront, u0, u1, vFront0, vFront1);
			addQuad(out,
					xRight, -halfH, zBack, u1, vOuter1,
					xRight, -halfH, zFront, u1, vOuter0,
					xLeft, -halfH, zFront, u0, vOuter0,
					xLeft, -halfH, zBack, u0, vOuter1,
					0, -1, 0);
			addQuad(out,
					xRight, -halfH + b, zFront, u1, vInner0,
					xRight, -halfH + b, zBack, u1, vInner1,
					xLeft, -halfH + b, zBack, u0, vInner1,
					xLeft, -halfH + b, zFront, u0, vInner0,
					0, 1, 0);
		}

		// Left bar (+X)
		for (int j = 0; j < hBlocks; j++) {
			float yTop = halfH - j;
			float yBot = halfH - (j + 1);
			float segTop = (j == 0) ? yTop - b : yTop;
			float segBot = (j == hBlocks - 1) ? yBot + b : yBot;
			addQuad(out,
					halfW - b, segBot, zFront, u1, vFront1,
					halfW - b, segTop, zFront, u0, vFront1,
					halfW, segTop, zFront, u0, vFront0,
					halfW, segBot, zFront, u1, vFront0,
					0, 0, -1);
			addQuad(out,
					halfW, yBot, zBack, u1, vOuter1,
					halfW, yBot, zFront, u1, vOuter0,
					halfW, yTop, zFront, u0, vOuter0,
					halfW, yTop, zBack, u0, vOuter1,
					1, 0, 0);
			addQuad(out,
					halfW - b, segBot, zFront, u1, vInner0,
					halfW - b, segBot, zBack, u1, vInner1,
					halfW - b, segTop, zBack, u0, vInner1,
					halfW - b, segTop, zFront, u0, vInner0,
					-1, 0, 0);
		}

		// Right bar (-X)
		for (int j = 0; j < hBlocks; j++) {
			float yTop = halfH - j;
			float yBot = halfH - (j + 1);
			float segTop = (j == 0) ? yTop - b : yTop;
			float segBot = (j == hBlocks - 1) ? yBot + b : yBot;
			addQuad(out,
					-halfW, segBot, zFront, u1, vFront0,
					-halfW, segTop, zFront, u0, vFront0,
					-halfW + b, segTop, zFront, u0, vFront1,
					-halfW + b, segBot, zFront, u1, vFront1,
					0, 0, -1);
			addQuad(out,
					-halfW, yBot, zFront, u1, vOuter0,
					-halfW, yBot, zBack, u1, vOuter1,
					-halfW, yTop, zBack, u0, vOuter1,
					-halfW, yTop, zFront, u0, vOuter0,
					-1, 0, 0);
			addQuad(out,
					-halfW + b, segBot, zBack, u1, vInner1,
					-halfW + b, segBot, zFront, u1, vInner0,
					-halfW + b, segTop, zFront, u0, vInner0,
					-halfW + b, segTop, zBack, u0, vInner1,
					1, 0, 0);
		}
	}

	private static void buildModularOrnament(List<Float> out, float halfW, float halfH, int wBlocks, int hBlocks, ScaleTier tier, float z, boolean clipToBorder) {
		switch (tier) {
			case SMALL -> buildSmallTier(out, halfW, halfH, wBlocks, hBlocks, z, clipToBorder);
			case MEDIUM -> buildMediumTier(out, halfW, halfH, wBlocks, hBlocks, z, clipToBorder);
			case LARGE -> buildLargeTier(out, halfW, halfH, wBlocks, hBlocks, z, clipToBorder);
		}
	}

	private static void buildSmallTier(List<Float> out, float halfW, float halfH, int wBlocks, int hBlocks, float z, boolean clipToBorder) {
		// 10x10 corners (0.3125 blk) at (0,32), (12,32), (24,32), (36,32)
		float cBlk = 10.0F / 32.0F;
		addOrnamentTile(out, halfW - cBlk, halfW, halfH - cBlk, halfH, z, 0, 32, 10, 10, clipToBorder, true, false, true, false);
		addOrnamentTile(out, -halfW, -halfW + cBlk, halfH - cBlk, halfH, z, 12, 32, 10, 10, clipToBorder, false, true, true, false);
		addOrnamentTile(out, halfW - cBlk, halfW, -halfH, -halfH + cBlk, z, 24, 32, 10, 10, clipToBorder, true, false, false, true);
		addOrnamentTile(out, -halfW, -halfW + cBlk, -halfH, -halfH + cBlk, z, 36, 32, 10, 10, clipToBorder, false, true, false, true);

		// Compact edge strips (8x6 px = 0.25 x 0.1875 blk) at (32,0) Top, (40,0) Bot, (48,0) Left, (56,0) Right
		float hSpan = wBlocks - 2.0F * cBlk;
		float edgeD = 6.0F / 32.0F;
		if (hSpan > 0.001F) {
			int segs = Math.max(1, Math.round(hSpan / 0.25F));
			float sw = hSpan / segs;
			for (int i = 0; i < segs; i++) {
				float sx0 = -hSpan * 0.5F + i * sw;
				addOrnamentTile(out, sx0, sx0 + sw, halfH - edgeD, halfH, z, 32, 0, 8, 6, clipToBorder, false, false, true, false);
				addOrnamentTile(out, sx0, sx0 + sw, -halfH, -halfH + edgeD, z, 40, 0, 8, 6, clipToBorder, false, false, false, true);
			}
		}
		float vSpan = hBlocks - 2.0F * cBlk;
		if (vSpan > 0.001F) {
			int segs = Math.max(1, Math.round(vSpan / 0.25F));
			float sh = vSpan / segs;
			for (int i = 0; i < segs; i++) {
				float sy0 = -vSpan * 0.5F + i * sh;
				addOrnamentTile(out, halfW - edgeD, halfW, sy0, sy0 + sh, z, 48, 0, 6, 8, clipToBorder, true, false, false, false);
				addOrnamentTile(out, -halfW, -halfW + edgeD, sy0, sy0 + sh, z, 56, 0, 6, 8, clipToBorder, false, true, false, false);
			}
		}
	}

	private static void buildMediumTier(List<Float> out, float halfW, float halfH, int wBlocks, int hBlocks, float z, boolean clipToBorder) {
		// 16x16 corners (0.5 blk) at (0,16), (16,16), (32,16), (48,16)
		float cBlk = 0.5F;
		addOrnamentTile(out, halfW - cBlk, halfW, halfH - cBlk, halfH, z, 0, 16, 16, 16, clipToBorder, true, false, true, false);
		addOrnamentTile(out, -halfW, -halfW + cBlk, halfH - cBlk, halfH, z, 16, 16, 16, 16, clipToBorder, false, true, true, false);
		addOrnamentTile(out, halfW - cBlk, halfW, -halfH, -halfH + cBlk, z, 32, 16, 16, 16, clipToBorder, true, false, false, true);
		addOrnamentTile(out, -halfW, -halfW + cBlk, -halfH, -halfH + cBlk, z, 48, 16, 16, 16, clipToBorder, false, true, false, true);

		// Horizontal: Center 32x12 (1.0 blk) + flanking fillers (16x10 for 3-blk, 32x10 for 4-blk)
		float cH = 12.0F / 32.0F;
		float fH = 10.0F / 32.0F;
		addOrnamentTile(out, -0.5F, 0.5F, halfH - cH, halfH, z, 0, 48, 32, 12, clipToBorder, false, false, true, false);
		addOrnamentTile(out, -0.5F, 0.5F, -halfH, -halfH + cH, z, 32, 48, 32, 12, clipToBorder, false, false, false, true);
		float hGap = (wBlocks - 2.0F) * 0.5F;
		if (hGap > 0.001F) {
			if (hGap <= 0.65F) {
				addOrnamentTile(out, 0.5F, halfW - cBlk, halfH - fH, halfH, z, 0, 64, 16, 10, clipToBorder, false, false, true, false);
				addOrnamentTile(out, -halfW + cBlk, -0.5F, halfH - fH, halfH, z, 16, 64, 16, 10, clipToBorder, false, false, true, false);
				addOrnamentTile(out, 0.5F, halfW - cBlk, -halfH, -halfH + fH, z, 32, 64, 16, 10, clipToBorder, false, false, false, true);
				addOrnamentTile(out, -halfW + cBlk, -0.5F, -halfH, -halfH + fH, z, 48, 64, 16, 10, clipToBorder, false, false, false, true);
			} else {
				addOrnamentTile(out, 0.5F, halfW - cBlk, halfH - fH, halfH, z, 0, 76, 32, 10, clipToBorder, false, false, true, false);
				addOrnamentTile(out, -halfW + cBlk, -0.5F, halfH - fH, halfH, z, 32, 76, 32, 10, clipToBorder, false, false, true, false);
				addOrnamentTile(out, 0.5F, halfW - cBlk, -halfH, -halfH + fH, z, 0, 88, 32, 10, clipToBorder, false, false, false, true);
				addOrnamentTile(out, -halfW + cBlk, -0.5F, -halfH, -halfH + fH, z, 32, 88, 32, 10, clipToBorder, false, false, false, true);
			}
		}

		// Vertical: Center 12x32 (1.0 blk) + flanking fillers
		float cW = 12.0F / 32.0F;
		float fW = 10.0F / 32.0F;
		addOrnamentTile(out, halfW - cW, halfW, -0.5F, 0.5F, z, 96, 48, 12, 32, clipToBorder, true, false, false, false);
		addOrnamentTile(out, -halfW, -halfW + cW, -0.5F, 0.5F, z, 112, 48, 12, 32, clipToBorder, false, true, false, false);
		float vGap = (hBlocks - 2.0F) * 0.5F;
		if (vGap > 0.001F) {
			if (vGap <= 0.65F) {
				addOrnamentTile(out, halfW - fW, halfW, 0.5F, halfH - cBlk, z, 64, 64, 10, 16, clipToBorder, true, false, false, false);
				addOrnamentTile(out, halfW - fW, halfW, -halfH + cBlk, -0.5F, z, 64, 80, 10, 16, clipToBorder, true, false, false, false);
				addOrnamentTile(out, -halfW, -halfW + fW, 0.5F, halfH - cBlk, z, 76, 64, 10, 16, clipToBorder, false, true, false, false);
				addOrnamentTile(out, -halfW, -halfW + fW, -halfH + cBlk, -0.5F, z, 76, 80, 10, 16, clipToBorder, false, true, false, false);
			} else {
				addOrnamentTile(out, halfW - fW, halfW, 0.5F, halfH - cBlk, z, 64, 96, 10, 32, clipToBorder, true, false, false, false);
				addOrnamentTile(out, halfW - fW, halfW, -halfH + cBlk, -0.5F, z, 76, 96, 10, 32, clipToBorder, true, false, false, false);
				addOrnamentTile(out, -halfW, -halfW + fW, 0.5F, halfH - cBlk, z, 88, 96, 10, 32, clipToBorder, false, true, false, false);
				addOrnamentTile(out, -halfW, -halfW + fW, -halfH + cBlk, -0.5F, z, 100, 96, 10, 32, clipToBorder, false, true, false, false);
			}
		}
	}

	private static void buildLargeTier(List<Float> out, float halfW, float halfH, int wBlocks, int hBlocks, float z, boolean clipToBorder) {
		// 24x24 grand corners (0.75 blk) at (128,0), (152,0), (176,0), (200,0)
		float cBlk = 24.0F / 32.0F; // 0.75
		addOrnamentTile(out, halfW - cBlk, halfW, halfH - cBlk, halfH, z, 128, 0, 24, 24, clipToBorder, true, false, true, false);
		addOrnamentTile(out, -halfW, -halfW + cBlk, halfH - cBlk, halfH, z, 152, 0, 24, 24, clipToBorder, false, true, true, false);
		addOrnamentTile(out, halfW - cBlk, halfW, -halfH, -halfH + cBlk, z, 176, 0, 24, 24, clipToBorder, true, false, false, true);
		addOrnamentTile(out, -halfW, -halfW + cBlk, -halfH, -halfH + cBlk, z, 200, 0, 24, 24, clipToBorder, false, true, false, true);

		// Horizontal: Grand Center 48x18 (1.5 x 0.5625 blk) + flanking 16x12 fillers (0.5 blk each on 4-block edge)
		float cHalfSpan = 0.75F; // 48px = 1.5 blk
		float cH = 18.0F / 32.0F;
		float fH = 12.0F / 32.0F;
		addOrnamentTile(out, -cHalfSpan, cHalfSpan, halfH - cH, halfH, z, 128, 24, 48, 18, clipToBorder, false, false, true, false);
		addOrnamentTile(out, -cHalfSpan, cHalfSpan, -halfH, -halfH + cH, z, 176, 24, 48, 18, clipToBorder, false, false, false, true);
		if (wBlocks > 3) {
			// Exact 0.5-block gap on each side of Grand Center (0.75 + 0.5 + 1.5 + 0.5 + 0.75 = 4.000!)
			addOrnamentTile(out, cHalfSpan, halfW - cBlk, halfH - fH, halfH, z, 168, 44, 16, 12, clipToBorder, false, false, true, false);
			addOrnamentTile(out, -halfW + cBlk, -cHalfSpan, halfH - fH, halfH, z, 184, 44, 16, 12, clipToBorder, false, false, true, false);
			addOrnamentTile(out, cHalfSpan, halfW - cBlk, -halfH, -halfH + fH, z, 168, 58, 16, 12, clipToBorder, false, false, false, true);
			addOrnamentTile(out, -halfW + cBlk, -cHalfSpan, -halfH, -halfH + fH, z, 184, 58, 16, 12, clipToBorder, false, false, false, true);
		}

		// Vertical: Grand Center 18x48 (0.5625 x 1.5 blk) + flanking 12x16 fillers on 4-block edge
		float cW = 18.0F / 32.0F;
		float fW = 12.0F / 32.0F;
		addOrnamentTile(out, halfW - cW, halfW, -cHalfSpan, cHalfSpan, z, 128, 44, 18, 48, clipToBorder, true, false, false, false);
		addOrnamentTile(out, -halfW, -halfW + cW, -cHalfSpan, cHalfSpan, z, 148, 44, 18, 48, clipToBorder, false, true, false, false);
		if (hBlocks > 3) {
			addOrnamentTile(out, halfW - fW, halfW, cHalfSpan, halfH - cBlk, z, 168, 72, 12, 16, clipToBorder, true, false, false, false);
			addOrnamentTile(out, halfW - fW, halfW, -halfH + cBlk, -cHalfSpan, z, 182, 72, 12, 16, clipToBorder, true, false, false, false);
			addOrnamentTile(out, -halfW, -halfW + fW, cHalfSpan, halfH - cBlk, z, 196, 72, 12, 16, clipToBorder, false, true, false, false);
			addOrnamentTile(out, -halfW, -halfW + fW, -halfH + cBlk, -cHalfSpan, z, 210, 72, 12, 16, clipToBorder, false, true, false, false);
		}
	}

	private static void addOrnamentTile(
			List<Float> out,
			float x0, float x1, float y0, float y1, float z,
			int px, int py, int pw, int ph,
			boolean clipToBorder,
			boolean touchLeft, boolean touchRight, boolean touchTop, boolean touchBottom
	) {
		float u0 = px / SHEET_W;
		float u1 = (px + pw) / SHEET_W;
		float v0 = py / SHEET_H;
		float v1 = (py + ph) / SHEET_H;

		if (!clipToBorder) {
			addOutwardQuad(out, x0, x1, y0, y1, z, u0, u1, v0, v1);
			return;
		}

		float w = x1 - x0;
		float h = y1 - y0;
		if (w <= 0.0001F || h <= 0.0001F) return;

		if (touchTop) {
			float band = Math.min(BORDER_WIDTH, h);
			float frac = band / h;
			addOutwardQuad(out, x0, x1, y1 - band, y1, z, u0, u1, v0, v0 + (v1 - v0) * frac);
		}
		if (touchBottom) {
			float band = Math.min(BORDER_WIDTH, h);
			float frac = band / h;
			addOutwardQuad(out, x0, x1, y0, y0 + band, z, u0, u1, v1 - (v1 - v0) * frac, v1);
		}
		if (touchLeft) {
			float band = Math.min(BORDER_WIDTH, w);
			float frac = band / w;
			float cy0 = touchBottom ? y0 + Math.min(BORDER_WIDTH, h) : y0;
			float cy1 = touchTop ? y1 - Math.min(BORDER_WIDTH, h) : y1;
			if (cy1 > cy0 + 0.0001F) {
				float cv0 = v0 + (v1 - v0) * ((y1 - cy1) / h);
				float cv1 = v0 + (v1 - v0) * ((y1 - cy0) / h);
				addOutwardQuad(out, x1 - band, x1, cy0, cy1, z, u0, u0 + (u1 - u0) * frac, cv0, cv1);
			}
		}
		if (touchRight) {
			float band = Math.min(BORDER_WIDTH, w);
			float frac = band / w;
			float cy0 = touchBottom ? y0 + Math.min(BORDER_WIDTH, h) : y0;
			float cy1 = touchTop ? y1 - Math.min(BORDER_WIDTH, h) : y1;
			if (cy1 > cy0 + 0.0001F) {
				float cv0 = v0 + (v1 - v0) * ((y1 - cy1) / h);
				float cv1 = v0 + (v1 - v0) * ((y1 - cy0) / h);
				addOutwardQuad(out, x0, x0 + band, cy0, cy1, z, u1 - (u1 - u0) * frac, u1, cv0, cv1);
			}
		}
	}

	private static void addOutwardQuad(List<Float> out, float x0, float x1, float y0, float y1, float z,
									   float u0, float u1, float v0, float v1) {
		addQuad(out,
				x0, y0, z, u1, v1,
				x0, y1, z, u1, v0,
				x1, y1, z, u0, v0,
				x1, y0, z, u0, v1,
				0, 0, -1);
	}

	private static void addQuad(List<Float> out,
								float x0, float y0, float z0, float u0, float v0,
								float x1, float y1, float z1, float u1, float v1,
								float x2, float y2, float z2, float u2, float v2,
								float x3, float y3, float z3, float u3, float v3,
								float nx, float ny, float nz) {
		out.add(x0); out.add(y0); out.add(z0); out.add(u0); out.add(v0);
		out.add(x1); out.add(y1); out.add(z1); out.add(u1); out.add(v1);
		out.add(x2); out.add(y2); out.add(z2); out.add(u2); out.add(v2);
		out.add(x3); out.add(y3); out.add(z3); out.add(u3); out.add(v3);
		out.add(nx); out.add(ny); out.add(nz);
	}

	private static float[] toArray(List<Float> list) {
		float[] arr = new float[list.size()];
		for (int i = 0; i < arr.length; i++) {
			arr[i] = list.get(i);
		}
		return arr;
	}
}
