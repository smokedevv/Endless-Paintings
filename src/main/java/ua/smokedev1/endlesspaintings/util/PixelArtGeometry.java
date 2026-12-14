package ua.smokedev1.endlesspaintings.util;

import java.util.function.BiConsumer;

/**
 * Pure, side-effect-free pixel-art rasterization and geometry helpers shared between
 * EaselScreen drawing primitives, live zoomed previews, and unit tests.
 */
public final class PixelArtGeometry {
	/**
	 * Exact symmetric pixel-circle masks for diameters 1..8 matching the artist reference chart.
	 */
	private static final String[][] CIRCLE_MASKS = {
			// 1x1
			{
					"#"
			},
			// 2x2
			{
					"##",
					"##"
			},
			// 3x3
			{
					".#.",
					"###",
					".#."
			},
			// 4x4
			{
					".##.",
					"####",
					"####",
					".##."
			},
			// 5x5
			{
					".###.",
					"#####",
					"#####",
					"#####",
					".###."
			},
			// 6x6
			{
					"..##..",
					".####.",
					"######",
					"######",
					".####.",
					"..##.."
			},
			// 7x7
			{
					"..###..",
					".#####.",
					"#######",
					"#######",
					"#######",
					".#####.",
					"..###.."
			},
			// 8x8
			{
					"..####..",
					".######.",
					"########",
					"########",
					"########",
					"########",
					".######.",
					"..####.."
			}
	};

	private PixelArtGeometry() {
	}

	/**
	 * Returns true if the local cell (gx, gy) in [0..diameter-1] belongs to the filled pixel circle.
	 */
	public static boolean isCircleMaskPixel(int diameter, int gx, int gy) {
		if (diameter <= 0 || gx < 0 || gy < 0 || gx >= diameter || gy >= diameter) {
			return false;
		}
		if (diameter <= CIRCLE_MASKS.length) {
			return CIRCLE_MASKS[diameter - 1][gy].charAt(gx) == '#';
		}
		double c = (diameter - 1) * 0.5;
		double r = diameter * 0.5 - 0.15;
		double dx = gx - c;
		double dy = gy - c;
		return dx * dx + dy * dy <= r * r;
	}

	/**
	 * Visits every pixel of a circular brush stamp centered at (cx, cy) with diameter {@code size} (1..N).
	 */
	public static void forEachBrushPixel(int cx, int cy, int size, BiConsumer<Integer, Integer> consumer) {
		int safeSize = Math.max(1, size);
		int start = -(safeSize - 1) / 2;
		for (int gy = 0; gy < safeSize; gy++) {
			int py = cy + start + gy;
			for (int gx = 0; gx < safeSize; gx++) {
				if (isCircleMaskPixel(safeSize, gx, gy)) {
					consumer.accept(cx + start + gx, py);
				}
			}
		}
	}

	/**
	 * Computes effective shape bounding box [minX, minY, maxX, maxY] from drag start and current cursor.
	 *
	 * @param centered   Ctrl modifier: expands symmetrically around (startX, startY) as center.
	 * @param lockSquare Shift modifier: constrains width == height (perfect circle / square).
	 */
	public static int[] computeShapeBounds(int startX, int startY, int currX, int currY, boolean centered, boolean lockSquare) {
		if (centered) {
			int rx = Math.abs(currX - startX);
			int ry = Math.abs(currY - startY);
			if (lockSquare) {
				int r = Math.max(rx, ry);
				rx = r;
				ry = r;
			}
			return new int[]{startX - rx, startY - ry, startX + rx, startY + ry};
		}
		int x1 = currX;
		int y1 = currY;
		if (lockSquare) {
			int dx = currX - startX;
			int dy = currY - startY;
			int side = Math.max(Math.abs(dx), Math.abs(dy));
			int sx = dx < 0 ? -1 : 1;
			int sy = dy < 0 ? -1 : 1;
			x1 = startX + sx * side;
			y1 = startY + sy * side;
		}
		return new int[]{
				Math.min(startX, x1),
				Math.min(startY, y1),
				Math.max(startX, x1),
				Math.max(startY, y1)
		};
	}

	/**
	 * Visits every canvas pixel covered by a Bresenham line stamped with a circular brush of {@code brushSize}.
	 */
	public static void forEachLinePixel(int x0, int y0, int x1, int y1, int brushSize, BiConsumer<Integer, Integer> consumer) {
		int dx = Math.abs(x1 - x0);
		int dy = Math.abs(y1 - y0);
		int sx = x0 < x1 ? 1 : -1;
		int sy = y0 < y1 ? 1 : -1;
		int err = dx - dy;
		int cx = x0;
		int cy = y0;
		while (true) {
			forEachBrushPixel(cx, cy, brushSize, consumer);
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

	/**
	 * Visits every canvas pixel covered by a rectangle (filled or outlined with {@code brushSize}).
	 */
	public static void forEachRectPixel(int minX, int minY, int maxX, int maxY, boolean filled, int brushSize, BiConsumer<Integer, Integer> consumer) {
		if (filled) {
			for (int y = minY; y <= maxY; y++) {
				for (int x = minX; x <= maxX; x++) {
					consumer.accept(x, y);
				}
			}
		} else {
			for (int x = minX; x <= maxX; x++) {
				forEachBrushPixel(x, minY, brushSize, consumer);
				forEachBrushPixel(x, maxY, brushSize, consumer);
			}
			for (int y = minY; y <= maxY; y++) {
				forEachBrushPixel(minX, y, brushSize, consumer);
				forEachBrushPixel(maxX, y, brushSize, consumer);
			}
		}
	}

	/**
	 * Visits every canvas pixel covered by an oval/circle inside [minX..maxX] x [minY..maxY].
	 * Uses exact artist circle masks for 1..8 square circles so small circles are crisp and perfectly symmetric.
	 */
	public static void forEachOvalPixel(int minX, int minY, int maxX, int maxY, boolean filled, int brushSize, BiConsumer<Integer, Integer> consumer) {
		int w = maxX - minX + 1;
		int h = maxY - minY + 1;
		if (w <= 0 || h <= 0) return;

		if (w == h && w <= CIRCLE_MASKS.length) {
			if (filled) {
				for (int gy = 0; gy < h; gy++) {
					for (int gx = 0; gx < w; gx++) {
						if (isCircleMaskPixel(w, gx, gy)) {
							consumer.accept(minX + gx, minY + gy);
						}
					}
				}
			} else {
				for (int gy = 0; gy < h; gy++) {
					for (int gx = 0; gx < w; gx++) {
						if (!isCircleMaskPixel(w, gx, gy)) continue;
						boolean edge = !isCircleMaskPixel(w, gx - 1, gy)
								|| !isCircleMaskPixel(w, gx + 1, gy)
								|| !isCircleMaskPixel(w, gx, gy - 1)
								|| !isCircleMaskPixel(w, gx, gy + 1);
						if (edge) {
							forEachBrushPixel(minX + gx, minY + gy, brushSize, consumer);
						}
					}
				}
			}
			return;
		}

		double cx = (minX + maxX) * 0.5;
		double cy = (minY + maxY) * 0.5;
		double rx = (maxX - minX) * 0.5 + 0.35;
		double ry = (maxY - minY) * 0.5 + 0.35;

		if (filled) {
			for (int y = minY; y <= maxY; y++) {
				double ny = (y - cy) / ry;
				for (int x = minX; x <= maxX; x++) {
					double nx = (x - cx) / rx;
					if (nx * nx + ny * ny <= 1.0) {
						consumer.accept(x, y);
					}
				}
			}
		} else {
			// Exact symmetric perimeter via 4-connected boundary of the filled ellipse
			for (int y = minY; y <= maxY; y++) {
				for (int x = minX; x <= maxX; x++) {
					if (!insideEllipse(x, y, cx, cy, rx, ry)) continue;
					boolean edge = !insideEllipse(x - 1, y, cx, cy, rx, ry)
							|| !insideEllipse(x + 1, y, cx, cy, rx, ry)
							|| !insideEllipse(x, y - 1, cx, cy, rx, ry)
							|| !insideEllipse(x, y + 1, cx, cy, rx, ry);
					if (edge) {
						forEachBrushPixel(x, y, brushSize, consumer);
					}
				}
			}
		}
	}

	private static boolean insideEllipse(int x, int y, double cx, double cy, double rx, double ry) {
		double nx = (x - cx) / rx;
		double ny = (y - cy) / ry;
		return nx * nx + ny * ny <= 1.0;
	}

	/**
	 * Resizes a pixel layer from (oldW x oldH) to (newW x newH) without losing drawn artwork.
	 *
	 * @param scaleToFit true = nearest-neighbor resample to fit the new resolution;
	 *                   false = keep 1:1 pixel scale centered (crop or pad with fillColor).
	 */
	public static int[] resizeLayer(int[] src, int oldW, int oldH, int newW, int newH, int fillColor, boolean scaleToFit) {
		int[] dst = new int[newW * newH];
		if (fillColor != 0) {
			java.util.Arrays.fill(dst, fillColor);
		}
		if (src == null || src.length != oldW * oldH || oldW <= 0 || oldH <= 0) {
			return dst;
		}
		if (scaleToFit) {
			for (int y = 0; y < newH; y++) {
				int sy = Math.min(oldH - 1, (int) ((y + 0.5) * oldH / newH));
				int dstRow = y * newW;
				int srcRow = sy * oldW;
				for (int x = 0; x < newW; x++) {
					int sx = Math.min(oldW - 1, (int) ((x + 0.5) * oldW / newW));
					dst[dstRow + x] = src[srcRow + sx];
				}
			}
		} else {
			int copyW = Math.min(oldW, newW);
			int copyH = Math.min(oldH, newH);
			int srcOffX = (oldW - copyW) / 2;
			int srcOffY = (oldH - copyH) / 2;
			int dstOffX = (newW - copyW) / 2;
			int dstOffY = (newH - copyH) / 2;
			for (int y = 0; y < copyH; y++) {
				System.arraycopy(src, (srcOffY + y) * oldW + srcOffX, dst, (dstOffY + y) * newW + dstOffX, copyW);
			}
		}
		return dst;
	}

	/**
	 * Extracts up to {@code maxColors} representative colors used in an artwork's pixels.
	 * Ignores blank linen (#E8DFCE) whenever other colors exist, and spreads picks across distinct RGB values
	 * when the image has more than {@code maxColors} unique colors.
	 */
	public static java.util.List<Integer> extractPalette(int[] argbPixels, int maxColors) {
		if (argbPixels == null || argbPixels.length == 0 || maxColors <= 0) {
			return java.util.List.of();
		}
		final int linenRgb = 0xE8DFCE;
		java.util.Map<Integer, Integer> counts = new java.util.HashMap<>();
		for (int c : argbPixels) {
			if ((c >>> 24) == 0) continue;
			int rgb = c & 0x00FFFFFF;
			counts.merge(rgb, 1, Integer::sum);
		}
		if (counts.isEmpty()) {
			return java.util.List.of();
		}
		if (counts.size() > 1) {
			counts.remove(linenRgb);
		}
		java.util.List<java.util.Map.Entry<Integer, Integer>> sorted = new java.util.ArrayList<>(counts.entrySet());
		sorted.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));

		java.util.List<Integer> result = new java.util.ArrayList<>(Math.min(maxColors, sorted.size()));
		if (sorted.size() <= maxColors) {
			for (var e : sorted) {
				result.add(0xFF000000 | e.getKey());
			}
			return result;
		}
		// Pass 1: greedily pick visually distinct colors (squared RGB distance >= 32^2)
		int minDistSq = 32 * 32;
		for (var e : sorted) {
			if (result.size() >= maxColors) break;
			int rgb = e.getKey();
			if (isDistinctEnough(rgb, result, minDistSq)) {
				result.add(0xFF000000 | rgb);
			}
		}
		// Pass 2: fill any remaining slots with next most frequent unused colors
		for (var e : sorted) {
			if (result.size() >= maxColors) break;
			int argb = 0xFF000000 | e.getKey();
			if (!result.contains(argb)) {
				result.add(argb);
			}
		}
		return result;
	}

	private static boolean isDistinctEnough(int rgb, java.util.List<Integer> existing, int minDistSq) {
		int r1 = (rgb >> 16) & 0xFF;
		int g1 = (rgb >> 8) & 0xFF;
		int b1 = rgb & 0xFF;
		for (int c : existing) {
			int dr = r1 - ((c >> 16) & 0xFF);
			int dg = g1 - ((c >> 8) & 0xFF);
			int db = b1 - (c & 0xFF);
			if (dr * dr + dg * dg + db * db < minDistSq) {
				return false;
			}
		}
		return true;
	}
}
